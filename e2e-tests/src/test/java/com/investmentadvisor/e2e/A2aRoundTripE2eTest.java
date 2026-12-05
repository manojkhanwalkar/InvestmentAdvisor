package com.investmentadvisor.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.investmentadvisor.a2a.AgentRegistry;
import com.investmentadvisor.a2a.StageClient;
import com.investmentadvisor.a2a.StageProtocolException;
import com.investmentadvisor.a2a.StageTimeoutException;
import com.investmentadvisor.a2a.StageTransportException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * STK-5 items 1 and 5: the orchestrator side (registry + client) and two agents on separate loopback ports, with
 * SEC-2 service tokens, complete a real A2A round trip over HTTP. No Docker, no internet, no model (C-1, C-3).
 */
@Tag("REQ-STK-5")
@Tag("REQ-C-3")
class A2aRoundTripE2eTest {

    // Fake per-agent tokens, set per test run; never real credentials.
    private static final String RESEARCH_TOKEN = "fake-research-token-for-tests";
    private static final String REVIEW_TOKEN = "fake-review-token-for-tests";

    private static ConfigurableApplicationContext research;
    private static ConfigurableApplicationContext review;
    private static AgentRegistry registry;
    private static final HttpClient RAW = HttpClient.newHttpClient();

    @BeforeAll
    static void startAgents() {
        research = StubAgents.start(StubAgents.ResearchStub.class, RESEARCH_TOKEN);
        review = StubAgents.start(StubAgents.ReviewStub.class, REVIEW_TOKEN);
        registry = new AgentRegistry(Map.of(
                StubAgents.RESEARCH_FIND, "http://127.0.0.1:" + StubAgents.port(research),
                StubAgents.REVIEW_CHECK, "http://127.0.0.1:" + StubAgents.port(review),
                StubAgents.REVIEW_SLOW, "http://127.0.0.1:" + StubAgents.port(review),
                "review.fail", "http://127.0.0.1:" + StubAgents.port(review)), Set.of("127.0.0.1"));
    }

    @AfterAll
    static void stopAgents() {
        research.close();
        review.close();
    }

    private static StageClient client(String skill, String token, Duration timeout) {
        return new StageClient(registry.urlFor(skill), token, Duration.ofSeconds(2), timeout);
    }

    private static HttpResponse<String> raw(String skill, String method, String path, String authorization, String body)
            throws IOException, InterruptedException {
        var builder = HttpRequest.newBuilder(URI.create(registry.urlFor(skill) + path)).timeout(Duration.ofSeconds(5));
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        builder.header("Content-Type", "application/json").header("A2A-Version", "1.0");
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return RAW.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void theAgentsRunOnSeparateLoopbackPorts() {
        assertThat(StubAgents.port(research)).isPositive().isNotEqualTo(StubAgents.port(review));
    }

    @Test
    @Tag("REQ-CON-4")
    void aStageRequestRoundTripsAsAStructuredDataPartToEachAgent() {
        Map<String, Object> request = Map.of("sessionId", "session-0001", "stage", "research",
                "profile", Map.of("riskTolerance", "moderate", "horizonYears", 10));

        var response = client(StubAgents.RESEARCH_FIND, RESEARCH_TOKEN, Duration.ofSeconds(5))
                .call(StubAgents.RESEARCH_FIND, request);

        assertThat(response).containsEntry("status", "ok").containsEntry("stage", "research")
                .containsEntry("echoSessionId", "session-0001");
        assertThat(response.get("findings")).asList().hasSize(1);
        assertThat(((Map<?, ?>) ((java.util.List<?>) response.get("findings")).get(0)).get("findingId"))
                .isEqualTo("stub-market-AAPL-1");

        var reviewResponse = client(StubAgents.REVIEW_CHECK, REVIEW_TOKEN, Duration.ofSeconds(5))
                .call(StubAgents.REVIEW_CHECK, Map.of("sessionId", "session-0001", "stage", "review"));
        assertThat(reviewResponse).containsEntry("verdict", "approved").containsEntry("stage", "review");
    }

    @Test
    @Tag("REQ-STK-4")
    @Tag("REQ-CON-4")
    void eachAgentServesItsCardWithSkillsAndABearerSecurityScheme() throws Exception {
        for (var skill : new String[] {StubAgents.RESEARCH_FIND, StubAgents.REVIEW_CHECK}) {
            // The card is public: no token.
            var card = raw(skill, "GET", "/.well-known/agent-card.json", null, null);
            assertThat(card.statusCode()).isEqualTo(200);
            var json = card.body();
            assertThat(json).contains("\"" + skill + "\"").contains("securitySchemes").contains("\"bearer\"")
                    .contains("securityRequirements").contains("serviceToken").contains("JSONRPC");
        }
        assertThat(raw(StubAgents.REVIEW_CHECK, "GET", "/.well-known/agent-card.json", null, null).body())
                .contains("review.slow").doesNotContain(RESEARCH_TOKEN).doesNotContain(REVIEW_TOKEN);
    }

    @Test
    @Tag("REQ-SEC-2")
    void aDirectCallWithoutATokenOrWithTheWrongTokenGets401() throws Exception {
        var body = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"SendMessage\",\"params\":{}}";
        assertThat(raw(StubAgents.RESEARCH_FIND, "POST", "/", null, body).statusCode()).isEqualTo(401);
        assertThat(raw(StubAgents.RESEARCH_FIND, "POST", "/", "Bearer wrong-token", body).statusCode()).isEqualTo(401);
        // Another agent's token does not open this agent.
        var other = raw(StubAgents.RESEARCH_FIND, "POST", "/", "Bearer " + REVIEW_TOKEN, body);
        assertThat(other.statusCode()).isEqualTo(401);
        assertThat(other.body()).isEmpty();

        assertThatThrownBy(() -> client(StubAgents.RESEARCH_FIND, "wrong-token", Duration.ofSeconds(5))
                .call(StubAgents.RESEARCH_FIND, Map.of("sessionId", "s")))
                .isInstanceOfSatisfying(StageTransportException.class, e -> assertThat(e.status()).isEqualTo(401));
        // Even the JSON-RPC endpoint's other paths are closed.
        assertThat(raw(StubAgents.RESEARCH_FIND, "GET", "/anything", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    @Tag("REQ-SEC-2")
    void anOversizedRequestGets413AndAMalformedOneAJsonRpcErrorNeverACrash() throws Exception {
        var huge = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"SendMessage\",\"params\":{\"pad\":\"" + "x".repeat(300 * 1024) + "\"}}";
        assertThat(raw(StubAgents.REVIEW_CHECK, "POST", "/", "Bearer " + REVIEW_TOKEN, huge).statusCode()).isEqualTo(413);

        // Same, chunked: the client does not declare a length.
        var chunked = HttpRequest.newBuilder(registry.urlFor(StubAgents.REVIEW_CHECK))
                .header("Authorization", "Bearer " + REVIEW_TOKEN).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new java.io.ByteArrayInputStream(huge.getBytes())))
                .build();
        assertThat(RAW.send(chunked, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(413);

        for (var bad : new String[] {
                "{not json",
                "[1,2]",
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"NoSuchMethod\",\"params\":{}}",
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"SendMessage\",\"params\":\"oops\"}",
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"SendMessage\",\"params\":{}}",
                "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"GetTask\",\"params\":{\"id\":\"t\"}}"}) {
            var response = raw(StubAgents.REVIEW_CHECK, "POST", "/", "Bearer " + REVIEW_TOKEN, bad);
            assertThat(response.statusCode()).as(bad).isEqualTo(200);
            assertThat(response.body()).as(bad).contains("\"error\"").doesNotContain("Exception").doesNotContain("\tat ");
        }
    }

    @Test
    void aMessageWithoutADataPartOrWithAnUnknownSkillIsAProtocolError() throws Exception {
        var noData = "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"SendMessage\",\"params\":{\"message\":{\"messageId\":\"m\","
                + "\"role\":\"ROLE_USER\",\"parts\":[{\"text\":\"hello\"}],\"metadata\":{\"skillId\":\"review.check\"}}}}";
        var response = raw(StubAgents.REVIEW_CHECK, "POST", "/", "Bearer " + REVIEW_TOKEN, noData);
        assertThat(response.body()).contains("\"error\"").contains("-32602");

        assertThatThrownBy(() -> client(StubAgents.REVIEW_CHECK, REVIEW_TOKEN, Duration.ofSeconds(5))
                .call("review.unknown", Map.of("sessionId", "s")))
                .isInstanceOfSatisfying(StageProtocolException.class, e -> assertThat(e.code()).isEqualTo(-32602));
    }

    @Test
    void aFailingHandlerIsAnOpaqueProtocolErrorOverTheWire() {
        assertThatThrownBy(() -> client("review.fail", REVIEW_TOKEN, Duration.ofSeconds(5)).call("review.fail", Map.of("sessionId", "s")))
                .isInstanceOfSatisfying(StageProtocolException.class, e -> {
                    assertThat(e.code()).isEqualTo(-32603);
                    assertThat(e.getMessage()).doesNotContain("boom");
                });
    }

    @Test
    @Tag("REQ-TST-2")
    @Tag("REQ-CON-7")
    void aSlowAgentEndsInAStageTimeoutAfterTheClientTimeout() {
        long start = System.nanoTime();
        assertThatThrownBy(() -> client(StubAgents.REVIEW_SLOW, REVIEW_TOKEN, Duration.ofMillis(200))
                .call(StubAgents.REVIEW_SLOW, Map.of("sessionId", "s")))
                .isInstanceOf(StageTimeoutException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void anUnreachableAgentIsATransportError() {
        var closed = new StageClient(URI.create("http://127.0.0.1:1"), "fake-token", Duration.ofSeconds(1), Duration.ofSeconds(1));
        assertThatThrownBy(() -> closed.call("x", Map.of()))
                .isInstanceOfSatisfying(StageTransportException.class, e -> assertThat(e.status()).isEqualTo(-1));
    }

    @Test
    void aClientNeedsATokenAndNonSkillRepliesAreProtocolErrors() throws Exception {
        assertThatThrownBy(() -> new StageClient(URI.create("http://127.0.0.1:1"), " ", Duration.ofSeconds(1), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);

        // A server that answers 200 with something that is not JSON-RPC, and one that answers JSON-RPC without data.
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        var replies = new java.util.concurrent.atomic.AtomicReference<>("not json");
        server.createContext("/", exchange -> {
            var bytes = replies.get().getBytes();
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            var client = new StageClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "fake-token",
                    Duration.ofSeconds(1), Duration.ofSeconds(2));
            assertThatThrownBy(() -> client.call("x", Map.of())).isInstanceOf(StageProtocolException.class);
            replies.set("{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"result\":{\"message\":{\"messageId\":\"m\",\"role\":\"ROLE_AGENT\","
                    + "\"parts\":[{\"text\":\"no data here\"}]}}}");
            assertThatThrownBy(() -> client.call("x", Map.of()))
                    .isInstanceOfSatisfying(StageProtocolException.class, e -> assertThat(e.code()).isZero());
        } finally {
            server.stop(0);
        }
    }
}
