package com.investmentadvisor.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.investmentadvisor.a2a.A2aRuntime;
import com.investmentadvisor.a2a.StageClient;
import com.investmentadvisor.a2a.StageException;
import com.investmentadvisor.a2a.StageProtocolException;
import com.investmentadvisor.a2a.StageTimeoutException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;

/** Fixes from the independent review of the STK-5 spike: leaks, number fidelity, limits, bounded reads, logging. */
@Tag("REQ-STK-5")
class A2aHardeningE2eTest {

    private static final String TOKEN = "fake-hardening-token-for-tests";
    private static final HttpClient RAW = HttpClient.newHttpClient();
    private static ConfigurableApplicationContext research;
    private static ConfigurableApplicationContext review;

    @BeforeAll
    static void start() {
        research = StubAgents.start(StubAgents.ResearchStub.class, TOKEN);
        review = StubAgents.start(StubAgents.ReviewStub.class, TOKEN);
    }

    @AfterAll
    static void stop() {
        research.close();
        review.close();
    }

    private static URI url(ConfigurableApplicationContext context) {
        return URI.create("http://127.0.0.1:" + StubAgents.port(context));
    }

    private static StageClient client(ConfigurableApplicationContext context, Duration timeout) {
        return new StageClient(url(context), TOKEN, Duration.ofSeconds(2), timeout);
    }

    private static HttpResponse<String> post(ConfigurableApplicationContext context, String contentType, String body)
            throws IOException, InterruptedException {
        var builder = HttpRequest.newBuilder(url(context)).timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + TOKEN).header("A2A-Version", "1.0");
        if (contentType != null) {
            builder.header("Content-Type", contentType);
        }
        return RAW.send(builder.POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void awaitNoOpenQueues(ConfigurableApplicationContext context) throws InterruptedException {
        var runtime = context.getBean(A2aRuntime.class);
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (runtime.openQueueCount() > 0 && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertThat(runtime.openQueueCount()).isZero();
    }

    @Test
    @Tag("REQ-CON-7")
    void noEventQueueIsLeftBehindAfterSuccessErrorsAndAbandonedCalls() throws Exception {
        try (var ok = client(review, Duration.ofSeconds(5)); var slow = client(review, Duration.ofMillis(200))) {
            for (int i = 0; i < 20; i++) {
                ok.call(StubAgents.REVIEW_CHECK, Map.of("sessionId", "s-" + i));
            }
            assertThatThrownBy(() -> ok.call("review.fail", Map.of())).isInstanceOf(StageProtocolException.class);
            assertThatThrownBy(() -> ok.call("review.unknown", Map.of())).isInstanceOf(StageProtocolException.class);
            // The client gives up after 200 ms; the agent finishes later and must still clean up.
            assertThatThrownBy(() -> slow.call(StubAgents.REVIEW_SLOW, Map.of())).isInstanceOf(StageTimeoutException.class);
        }
        awaitNoOpenQueues(review);
    }

    @Test
    @Tag("REQ-CON-4")
    void numbersKeepTheirTypeAndValueBothWays() {
        Map<String, Object> request = Map.of("horizonYears", 10, "huge", 9007199254740993L,
                "weight", new BigDecimal("33.30"), "ratio", new BigDecimal("0.1"));
        try (var c = client(research, Duration.ofSeconds(5))) {
            var back = c.call(StubAgents.RESEARCH_ECHO, request);
            assertThat(back.get("horizonYears")).isInstanceOf(Integer.class).isEqualTo(10);
            assertThat(back.get("huge")).isInstanceOf(Long.class).isEqualTo(9007199254740993L);
            assertThat(back.get("weight")).isEqualTo(new BigDecimal("33.30"));
            assertThat(back.get("ratio")).isEqualTo(new BigDecimal("0.1"));
        }
    }

    @Test
    void anApplicationWithItsOwnExecutorServiceBeanStillStartsAndServes() {
        try (var context = StubAgents.start(StubAgents.ClashingExecutorStub.class, TOKEN);
             var c = new StageClient(url(context), TOKEN, Duration.ofSeconds(2), Duration.ofSeconds(5))) {
            assertThat(context.getBeansOfType(java.util.concurrent.ExecutorService.class)).hasSize(1)
                    .containsKey("applicationOwnExecutor");
            assertThat(c.call(StubAgents.RESEARCH_FIND, Map.of("sessionId", "s"))).containsEntry("status", "ok");
        }
    }

    @Test
    @Tag("REQ-SEC-2")
    void theRateLimitAnswers429WithRetryAfter() throws Exception {
        try (var context = StubAgents.start(StubAgents.ReviewStub.class, TOKEN,
                "a2a.rate-limit.requests-per-second=0.5", "a2a.rate-limit.burst=2")) {
            assertThat(post(context, "application/json", "{}").statusCode()).isEqualTo(200);
            assertThat(post(context, "application/json", "{}").statusCode()).isEqualTo(200);
            var limited = post(context, "application/json", "{}");
            assertThat(limited.statusCode()).isEqualTo(429);
            assertThat(limited.headers().firstValue("Retry-After")).contains("2");
        }
    }

    @Test
    @Tag("REQ-SEC-2")
    void theConcurrencyCapAnswers503WithRetryAfterWhileACallIsInFlight() throws Exception {
        try (var context = StubAgents.start(StubAgents.ReviewStub.class, TOKEN, "a2a.max-concurrent=1")) {
            var slowCall = Thread.ofVirtual().start(() -> {
                try (var c = client(context, Duration.ofSeconds(5))) {
                    c.call(StubAgents.REVIEW_SLOW, Map.of());
                }
            });
            Thread.sleep(500);
            var busy = post(context, "application/json", "{}");
            assertThat(busy.statusCode()).isEqualTo(503);
            assertThat(busy.headers().firstValue("Retry-After")).contains("1");
            slowCall.join();
            assertThat(post(context, "application/json", "{}").statusCode()).isEqualTo(200);
        }
    }

    @Test
    void anOversizedResponseIsAProtocolErrorNotReadIntoMemory() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] big = new byte[2 * 1024 * 1024];
        java.util.Arrays.fill(big, (byte) 'x');
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(200, big.length);
            try (var out = exchange.getResponseBody()) {
                out.write(big);
            } catch (IOException ignored) {
                // the client stops reading once it has seen enough
            }
        });
        server.start();
        try {
            var base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            try (var defaults = new StageClient(base, TOKEN, Duration.ofSeconds(1), Duration.ofSeconds(5));
                 var small = new StageClient(base, TOKEN, Duration.ofSeconds(1), Duration.ofSeconds(5), 100)) {
                assertThatThrownBy(() -> defaults.call("x", Map.of()))
                        .isInstanceOf(StageProtocolException.class).hasMessageContaining("exceeds");
                assertThatThrownBy(() -> small.call("x", Map.of()))
                        .isInstanceOf(StageProtocolException.class).hasMessageContaining("100");
            }
            assertThatThrownBy(() -> new StageClient(base, TOKEN, Duration.ofSeconds(1), Duration.ofSeconds(1), 0))
                    .isInstanceOf(IllegalArgumentException.class);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aTruncatedResponseIsATransportErrorAndAnInterruptKeepsItsFlag() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(200, 1000);
            exchange.getResponseBody().write(new byte[10]);
            exchange.getResponseBody().flush();
            exchange.close();
        });
        server.start();
        try (var c = new StageClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), TOKEN,
                Duration.ofSeconds(1), Duration.ofSeconds(5))) {
            assertThatThrownBy(() -> c.call("x", Map.of())).isInstanceOf(StageException.class);
            Thread.currentThread().interrupt();
            assertThatThrownBy(() -> c.call("x", Map.of())).isInstanceOf(StageException.class);
            assertThat(Thread.interrupted()).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aNonJsonContentTypeOrEmptyBodyGetsAJsonRpcErrorNot415() throws Exception {
        for (var contentType : new String[] {"text/plain", "application/xml", null}) {
            var response = post(review, contentType, "hello");
            assertThat(response.statusCode()).as(String.valueOf(contentType)).isEqualTo(200);
            assertThat(response.body()).contains("\"error\"");
        }
        var empty = post(review, "application/json", "");
        assertThat(empty.statusCode()).isEqualTo(200);
        assertThat(empty.body()).contains("\"error\"");
    }

    @Test
    void anUnserializableRequestIsAProtocolErrorAndLoggedAsAFailure() {
        var appender = attach(LoggerFactory.getLogger(StageClient.class));
        try (var c = client(review, Duration.ofSeconds(5))) {
            assertThatThrownBy(() -> c.call(StubAgents.REVIEW_CHECK, Map.of("bad", new Unserializable("x"))))
                    .isInstanceOf(StageProtocolException.class);
        } finally {
            detach(LoggerFactory.getLogger(StageClient.class), appender);
        }
        assertThat(appender.list).extracting(ILoggingEvent::getFormattedMessage)
                .anyMatch(m -> m.contains("outcome=StageProtocolException")).noneMatch(m -> m.contains("outcome=ok"));
    }

    /** Jackson cannot serialize this: its accessor throws. */
    public record Unserializable(String value) {
        @Override
        public String value() {
            throw new IllegalStateException("no");
        }
    }

    @Test
    void closingTheClientIsIdempotentAndLaterCallsFailAsStageExceptions() {
        var c = client(review, Duration.ofSeconds(5));
        c.close();
        c.close();
        assertThatThrownBy(() -> c.call(StubAgents.REVIEW_CHECK, Map.of())).isInstanceOf(StageException.class);
    }

    @Test
    @Tag("REQ-PRV-2")
    void noPayloadTextIsLoggedByEitherSide() {
        String sentinel = "SENTINEL-7c1e9b-personal-answer";
        var root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        var appender = attach(root);
        try (var c = client(research, Duration.ofSeconds(5)); var r = client(review, Duration.ofSeconds(5))) {
            assertThat(c.call(StubAgents.RESEARCH_FIND, Map.of("sessionId", sentinel))).containsEntry("echoSessionId", sentinel);
            assertThatThrownBy(() -> r.call("review.fail", Map.of("sessionId", sentinel))).isInstanceOf(StageProtocolException.class);
            assertThatThrownBy(() -> r.call("review.unknown", Map.of("sessionId", sentinel))).isInstanceOf(StageProtocolException.class);
        } finally {
            detach(root, appender);
        }
        assertThat(appender.list).isNotEmpty();
        for (var event : List.copyOf(appender.list)) {
            assertThat(event.getFormattedMessage()).doesNotContain(sentinel);
            assertThat(String.valueOf(event.getThrowableProxy())).doesNotContain(sentinel);
        }
    }

    private static ListAppender<ILoggingEvent> attach(org.slf4j.Logger logger) {
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        ((Logger) logger).addAppender(appender);
        return appender;
    }

    private static void detach(org.slf4j.Logger logger, ListAppender<ILoggingEvent> appender) {
        ((Logger) logger).detachAppender(appender);
    }

}
