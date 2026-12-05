package com.investmentadvisor.a2a;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.a2aproject.sdk.grpc.utils.JSONRPCUtils;
import org.a2aproject.sdk.grpc.utils.ProtoUtils;
import org.a2aproject.sdk.jsonrpc.common.wrappers.A2AResponse;
import org.a2aproject.sdk.spec.DataPart;
import org.a2aproject.sdk.spec.Message;
import org.a2aproject.sdk.spec.MessageSendParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The orchestrator's side of one stage call: sends a single A2A {@code SendMessage} carrying a data part and returns
 * the data part of the reply as a map.
 *
 * <p>Every call has a connect timeout and a request timeout, and the client never retries: retries live in the
 * orchestrator's stage logic so there is one retry layer (CON-7). It builds the request with the SDK's own JSON-RPC
 * mapping, so what it sends is what the SDK server parses. Payload text is never logged (PRV-2).
 */
public final class StageClient {

    private static final Logger log = LoggerFactory.getLogger(StageClient.class);

    /** The metadata key of the skill id in the message; the payload itself stays a pure request body. */
    static final String SKILL_METADATA_KEY = "skillId";

    private final HttpClient http;
    private final URI endpoint;
    private final String token;
    private final Duration requestTimeout;

    /**
     * Creates a client for one agent.
     *
     * @param baseUrl        the agent's base URL (from the {@link AgentRegistry}, never from user input)
     * @param token          the agent's service token (SEC-2), sent as a bearer token
     * @param connectTimeout how long to wait for the TCP connection
     * @param requestTimeout how long to wait for the agent's response
     */
    public StageClient(URI baseUrl, String token, Duration connectTimeout, Duration requestTimeout) {
        this.endpoint = Objects.requireNonNull(baseUrl, "baseUrl");
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("token must not be blank");
        }
        this.token = token;
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout");
        this.http = HttpClient.newBuilder().connectTimeout(Objects.requireNonNull(connectTimeout, "connectTimeout")).build();
    }

    /**
     * Calls a skill and waits for the answer.
     *
     * @param skillId the skill to run, e.g. {@code research.find}
     * @param request the request payload
     * @return the response payload
     * @throws StageTimeoutException   when the connect or request timeout expires
     * @throws StageTransportException when the connection fails or the agent answers non-2xx (401, 413, 5xx ...)
     * @throws StageProtocolException  for a JSON-RPC error or a reply without a structured payload
     */
    public Map<String, Object> call(String skillId, Map<String, Object> request) {
        long start = System.nanoTime();
        String outcome = "ok";
        try {
            return parse(send(buildBody(skillId, request)));
        } catch (StageException e) {
            outcome = e.getClass().getSimpleName();
            throw e;
        } finally {
            log.info("stage call skill={} outcome={} durationMs={}", skillId, outcome, (System.nanoTime() - start) / 1_000_000);
        }
    }

    private static String buildBody(String skillId, Map<String, Object> request) {
        Message message = Message.builder()
                .role(Message.Role.ROLE_USER)
                .messageId(UUID.randomUUID().toString())
                .parts(new DataPart(request))
                .metadata(Map.of(SKILL_METADATA_KEY, skillId))
                .build();
        var params = MessageSendParams.builder().message(message).build();
        return JSONRPCUtils.toJsonRPCRequest(UUID.randomUUID().toString(), "SendMessage",
                ProtoUtils.ToProto.sendMessageRequest(params));
    }

    private String send(String body) {
        HttpRequest httpRequest = HttpRequest.newBuilder(endpoint)
                .timeout(requestTimeout)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("A2A-Version", "1.0")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<String> response = http.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new StageTransportException(response.statusCode());
            }
            return response.body();
        } catch (HttpTimeoutException e) {
            throw new StageTimeoutException("agent did not answer in time", e);
        } catch (IOException e) {
            throw new StageTransportException("agent call failed: " + e.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StageTransportException("agent call interrupted", e);
        }
    }

    private static Map<String, Object> parse(String body) {
        A2AResponse<?> response;
        try {
            response = JSONRPCUtils.parseResponseBody(body, "SendMessage");
        } catch (Exception e) {
            throw new StageProtocolException("agent reply is not a valid JSON-RPC response", 0, e);
        }
        if (response.getError() != null) {
            int code = response.getError().getCode() == null ? 0 : response.getError().getCode();
            throw new StageProtocolException("agent returned JSON-RPC error " + code, code, null);
        }
        if (response.getResult() instanceof Message message) {
            var data = DataParts.firstData(message.parts());
            if (data.isPresent()) {
                return data.get();
            }
        }
        throw new StageProtocolException("agent reply has no structured data part", 0, null);
    }
}
