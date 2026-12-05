package com.investmentadvisor.a2a;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.a2aproject.sdk.jsonrpc.common.wrappers.SendMessageRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.SendMessageResponse;
import org.a2aproject.sdk.server.ServerCallContext;
import org.a2aproject.sdk.server.events.EventQueue;
import org.a2aproject.sdk.server.events.InMemoryQueueManager;
import org.a2aproject.sdk.server.events.MainEventBus;
import org.a2aproject.sdk.server.events.MainEventBusProcessor;
import org.a2aproject.sdk.server.events.QueueManager;
import org.a2aproject.sdk.server.requesthandlers.DefaultRequestHandler;
import org.a2aproject.sdk.server.tasks.InMemoryTaskStore;
import org.a2aproject.sdk.server.tasks.PushNotificationSender;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.transport.jsonrpc.handler.JSONRPCHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.EventListener;

/**
 * Owns the SDK server components of one agent (store, event bus, queues, executor, handler) as a single bean, so none
 * of them is visible by type: an application that defines its own {@code ExecutorService} does not clash with ours.
 *
 * <p>It also closes the per-call event queue. A stage call replies with a message and never creates a final task, so
 * the SDK would keep that call's queue in memory forever; {@link #send} closes it once the call has finished.
 */
public final class A2aRuntime implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(A2aRuntime.class);

    private final AgentSpec spec;
    private final String publicUrl;
    private final ApplicationContext owner;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final MainEventBusProcessor processor;
    private final DefaultRequestHandler requestHandler;
    private final TrackingQueueManager queues;
    private volatile int localPort = -1;
    private volatile JSONRPCHandler handler;

    /**
     * Builds the runtime.
     *
     * @param spec       the agent's skills, for its card
     * @param stage      the stage handler to run
     * @param publicUrl  the card's URL, or blank to use {@code http://localhost:<port>} once the server is up
     * @param owner      the application context this runtime belongs to; web server events of other contexts are ignored
     */
    A2aRuntime(AgentSpec spec, StageHandler stage, String publicUrl, ApplicationContext owner) {
        this.spec = spec;
        this.publicUrl = publicUrl;
        this.owner = owner;
        var store = new InMemoryTaskStore();
        var bus = new MainEventBus();
        this.queues = new TrackingQueueManager(new InMemoryQueueManager(store, bus));
        this.processor = new MainEventBusProcessor(bus, store, PushNotificationSender.NOOP, queues);
        this.processor.start();
        // Not a Spring bean on purpose: DefaultRequestHandler carries CDI annotations Spring would try to honour.
        this.requestHandler = DefaultRequestHandler.builder()
                .agentExecutor(new StageAgentExecutor(spec, stage))
                .taskStore(store)
                .queueManager(queues)
                .mainEventBusProcessor(processor)
                .executor(executor)
                .eventConsumerExecutor(executor)
                .pushNotificationsEnabled(false)
                // Calls are authenticated by the service token filter, not per user (A-2).
                .authorizationRequired(false)
                .build();
    }

    /** Records the main server's port for the card URL; ignores other contexts and the management server. */
    @EventListener
    void onWebServerReady(WebServerInitializedEvent event) {
        if (event.getApplicationContext() == owner && event.getApplicationContext().getServerNamespace() == null) {
            localPort = event.getWebServer().getPort();
        }
    }

    /** The SDK handler, created on first use because the card's URL needs the port, unknown until the server is up. */
    JSONRPCHandler handler() {
        JSONRPCHandler h = handler;
        if (h != null) {
            return h;
        }
        synchronized (this) {
            if (handler == null) {
                if (publicUrl.isBlank() && localPort < 0) {
                    throw new IllegalStateException("web server port not known yet");
                }
                String url = publicUrl.isBlank() ? "http://localhost:" + localPort : publicUrl;
                handler = new JSONRPCHandler(A2aServerSupport.agentCard(spec, url), requestHandler, executor);
            }
            return handler;
        }
    }

    /** Runs one {@code SendMessage} and then closes the queues this call created, whatever the outcome. */
    SendMessageResponse send(SendMessageRequest request, ServerCallContext context) {
        try {
            return handler().onMessageSend(request, context);
        } finally {
            queues.closeRecorded();
        }
    }

    /** How many per-call event queues are still open; 0 when no call is in progress. For monitoring and tests. */
    public int openQueueCount() {
        return queues.openCount();
    }

    @Override
    public void close() {
        stopProcessor();
        executor.shutdown();
    }

    /** The SDK's {@code stop()} is package-private (it is a CDI {@code @PreDestroy}), so Spring-less code must call it reflectively. */
    private void stopProcessor() {
        try {
            var stop = MainEventBusProcessor.class.getDeclaredMethod("stop");
            stop.setAccessible(true);
            stop.invoke(processor);
        } catch (ReflectiveOperationException | RuntimeException e) {
            log.warn("could not stop the event bus processor error={}", e.getClass().getSimpleName());
        }
    }

    /**
     * Remembers which task ids the current thread's call touched, so the call can close exactly those queues. The SDK
     * creates the queue on the calling thread inside {@code onMessageSend}.
     */
    static final class TrackingQueueManager implements QueueManager {

        private final QueueManager delegate;
        private final Set<String> known = ConcurrentHashMap.newKeySet();
        private final ThreadLocal<Set<String>> recorded = ThreadLocal.withInitial(HashSet::new);

        TrackingQueueManager(QueueManager delegate) {
            this.delegate = delegate;
        }

        void closeRecorded() {
            Set<String> ids = recorded.get();
            recorded.remove();
            ids.forEach(delegate::close);
        }

        int openCount() {
            known.removeIf(id -> delegate.get(id) == null);
            return known.size();
        }

        private void note(String taskId) {
            known.add(taskId);
            recorded.get().add(taskId);
        }

        @Override
        public void add(String taskId, EventQueue queue) {
            delegate.add(taskId, queue);
            note(taskId);
        }

        @Override
        public EventQueue createOrTap(String taskId) {
            EventQueue queue = delegate.createOrTap(taskId);
            note(taskId);
            return queue;
        }

        @Override
        public EventQueue get(String taskId) {
            return delegate.get(taskId);
        }

        @Override
        public EventQueue tap(String taskId) {
            return delegate.tap(taskId);
        }

        @Override
        public void close(String taskId) {
            delegate.close(taskId);
        }

        @Override
        public void awaitQueuePollerStart(EventQueue queue) throws InterruptedException {
            delegate.awaitQueuePollerStart(queue);
        }

        @Override
        public int getActiveChildQueueCount(String taskId) {
            return delegate.getActiveChildQueueCount(taskId);
        }

        @Override
        public EventQueue.EventQueueBuilder getEventQueueBuilder(String taskId) {
            return delegate.getEventQueueBuilder(taskId);
        }

        @Override
        public EventQueue.EventQueueBuilder createBaseEventQueueBuilder(String taskId) {
            return delegate.createBaseEventQueueBuilder(taskId);
        }
    }
}
