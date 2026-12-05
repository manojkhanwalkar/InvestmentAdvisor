package com.investmentadvisor.a2a;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.a2aproject.sdk.server.agentexecution.AgentExecutor;
import org.a2aproject.sdk.server.events.InMemoryQueueManager;
import org.a2aproject.sdk.server.events.MainEventBus;
import org.a2aproject.sdk.server.events.MainEventBusProcessor;
import org.a2aproject.sdk.server.events.QueueManager;
import org.a2aproject.sdk.server.requesthandlers.DefaultRequestHandler;
import org.a2aproject.sdk.server.tasks.InMemoryTaskStore;
import org.a2aproject.sdk.server.tasks.PushNotificationSender;
import org.a2aproject.sdk.spec.AgentCapabilities;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.AgentSkill;
import org.a2aproject.sdk.spec.HTTPAuthSecurityScheme;
import org.a2aproject.sdk.spec.SecurityRequirement;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.a2aproject.sdk.transport.jsonrpc.handler.JSONRPCHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;

/**
 * Wires the SDK's server components by hand (the SDK's reference servers use CDI) and the two filters that guard the
 * endpoint. Imported through {@link EnableA2aAgent}; needs an {@link AgentSpec} and a {@link StageHandler} bean.
 */
@Configuration(proxyBeanMethods = false)
class A2aServerSupport {

    /** A stage request is one structured payload; 256 KiB is far beyond a real one (A-8). */
    static final int MAX_REQUEST_BYTES = 256 * 1024;

    /** The card's security scheme name, referenced by the security requirement. */
    static final String BEARER_SCHEME = "serviceToken";

    private volatile int localPort = -1;

    @EventListener
    void onWebServerReady(WebServerInitializedEvent event) {
        localPort = event.getWebServer().getPort();
    }

    /** SEC-2: runs first, so an unauthenticated caller costs the server nothing. */
    @Bean
    FilterRegistrationBean<ServiceTokenFilter> serviceTokenFilter(@Value("${a2a.service-token:}") String token) {
        var registration = new FilterRegistrationBean<>(new ServiceTokenFilter(token));
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }

    @Bean
    FilterRegistrationBean<RequestSizeLimitFilter> requestSizeLimitFilter() {
        var registration = new FilterRegistrationBean<>(new RequestSizeLimitFilter(MAX_REQUEST_BYTES));
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return registration;
    }

    @Bean
    A2aJsonRpcController a2aJsonRpcController(Supplier<JSONRPCHandler> a2aJsonRpcHandler) {
        return new A2aJsonRpcController(a2aJsonRpcHandler);
    }

    @Bean(destroyMethod = "shutdown")
    ExecutorService a2aExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Bean(initMethod = "start")
    MainEventBusProcessor a2aMainEventBusProcessor(MainEventBus bus, InMemoryTaskStore store, QueueManager queues) {
        return new MainEventBusProcessor(bus, store, PushNotificationSender.NOOP, queues);
    }

    @Bean
    InMemoryTaskStore a2aTaskStore() {
        return new InMemoryTaskStore();
    }

    @Bean
    MainEventBus a2aMainEventBus() {
        return new MainEventBus();
    }

    @Bean
    QueueManager a2aQueueManager(InMemoryTaskStore store, MainEventBus bus) {
        return new InMemoryQueueManager(store, bus);
    }

    /**
     * The card's URL needs the real port, which with {@code server.port=0} is known only once the web server is up,
     * so the handler is built on first use. {@code a2a.public-url} overrides it. The SDK's
     * {@code DefaultRequestHandler} is deliberately not a bean: it carries CDI annotations Spring would try to honour.
     */
    @Bean
    Supplier<JSONRPCHandler> a2aJsonRpcHandler(AgentSpec spec, StageHandler stageHandler, InMemoryTaskStore store,
            QueueManager queues, MainEventBusProcessor processor, ExecutorService executor,
            @Value("${a2a.public-url:}") String publicUrl) {
        AgentExecutor agentExecutor = new StageAgentExecutor(spec, stageHandler);
        var requestHandler = DefaultRequestHandler.builder()
                .agentExecutor(agentExecutor)
                .taskStore(store)
                .queueManager(queues)
                .mainEventBusProcessor(processor)
                .executor(executor)
                .eventConsumerExecutor(executor)
                .pushNotificationsEnabled(false)
                // Calls are authenticated by the service token filter, not per user (A-2).
                .authorizationRequired(false)
                .build();
        return new Supplier<>() {
            private volatile JSONRPCHandler handler;

            @Override
            public synchronized JSONRPCHandler get() {
                if (handler == null) {
                    String url = publicUrl.isBlank() ? "http://localhost:" + requirePort() : publicUrl;
                    handler = new JSONRPCHandler(agentCard(spec, url), requestHandler, executor);
                }
                return handler;
            }
        };
    }

    private int requirePort() {
        if (localPort < 0) {
            throw new IllegalStateException("web server port not known yet");
        }
        return localPort;
    }

    /** The Agent Card (CON-4): skills, JSON-RPC interface, and an HTTP bearer scheme every call must satisfy (SEC-2). */
    static AgentCard agentCard(AgentSpec spec, String url) {
        List<AgentSkill> skills = spec.skills().stream()
                .map(s -> AgentSkill.builder().id(s.id()).name(s.name()).description(s.description())
                        .tags(List.of("investment-advisor")).build())
                .toList();
        return AgentCard.builder()
                .name(spec.name())
                .description(spec.description())
                .version(spec.version())
                .supportedInterfaces(List.of(new AgentInterface(TransportProtocol.JSONRPC.asString(), url)))
                .capabilities(AgentCapabilities.builder().streaming(false).pushNotifications(false).build())
                .defaultInputModes(List.of("application/json"))
                .defaultOutputModes(List.of("application/json"))
                .skills(skills)
                .securitySchemes(Map.of(BEARER_SCHEME, HTTPAuthSecurityScheme.builder().scheme("bearer").build()))
                .securityRequirements(List.of(SecurityRequirement.builder().scheme(BEARER_SCHEME, List.of()).build()))
                .build();
    }
}
