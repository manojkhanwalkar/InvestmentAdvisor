package com.investmentadvisor.a2a;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Flow;
import java.util.Objects;
import java.util.UUID;
import org.a2aproject.sdk.grpc.utils.JSONRPCUtils;
import org.a2aproject.sdk.grpc.utils.ProtoUtils;
import org.a2aproject.sdk.jsonrpc.common.wrappers.A2AResponse;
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
public final class StageClient implements AutoCloseable {

    /** Default cap on a response body: 1 MiB, far above a real stage response (A-8). */
    public static final int DEFAULT_MAX_RESPONSE_BYTES = 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(StageClient.class);

    /** The metadata key of the skill id in the message; the payload itself stays a pure request body. */
    static final String SKILL_METADATA_KEY = "skillId";

    private final HttpClient http;
    private final URI endpoint;
    private final String token;
    private final Duration requestTimeout;
    private final int maxResponseBytes;

    /**
     * Creates a client for one agent.
     *
     * @param baseUrl        the agent's base URL (from the {@link AgentRegistry}, never from user input)
     * @param token          the agent's service token (SEC-2), sent as a bearer token
     * @param connectTimeout how long to wait for the TCP connection
     * @param requestTimeout how long to wait for the agent's response
     */
    public StageClient(URI baseUrl, String token, Duration connectTimeout, Duration requestTimeout) {
        this(baseUrl, token, connectTimeout, requestTimeout, DEFAULT_MAX_RESPONSE_BYTES);
    }

    /**
     * Creates a client with an explicit response size cap.
     *
     * @param maxResponseBytes the largest response body accepted; a larger one is a {@link StageProtocolException}
     */
    public StageClient(URI baseUrl, String token, Duration connectTimeout, Duration requestTimeout, int maxResponseBytes) {
        if (maxResponseBytes < 1) {
            throw new IllegalArgumentException("maxResponseBytes must be positive");
        }
        this.maxResponseBytes = maxResponseBytes;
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
        } catch (RuntimeException e) {
            outcome = e.getClass().getSimpleName();
            throw e;
        } finally {
            log.info("stage call skill={} outcome={} durationMs={}", skillId, outcome, (System.nanoTime() - start) / 1_000_000);
        }
    }

    private static String buildBody(String skillId, Map<String, Object> request) {
        try {
            return buildBodyUnchecked(skillId, request);
        } catch (RuntimeException e) {
            throw new StageProtocolException("request payload cannot be serialized", 0, e);
        }
    }

    private static String buildBodyUnchecked(String skillId, Map<String, Object> request) {
        Message message = Message.builder()
                .role(Message.Role.ROLE_USER)
                .messageId(UUID.randomUUID().toString())
                .parts(Payloads.toPart(request))
                .metadata(Map.of(SKILL_METADATA_KEY, skillId))
                .build();
        var params = MessageSendParams.builder().message(message).build();
        return JSONRPCUtils.toJsonRPCRequest(UUID.randomUUID().toString(), "SendMessage",
                ProtoUtils.ToProto.sendMessageRequest(params));
    }

    /** Closes the underlying HTTP client; call it when the agent is no longer used. */
    @Override
    public void close() {
        http.close();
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
            // Keeps at most maxResponseBytes in memory; a longer body is drained and reported, not buffered.
            HttpResponse<byte[]> response = http.send(httpRequest, info -> {
                var collector = new BoundedCollector(maxResponseBytes);
                return HttpResponse.BodySubscribers.mapping(
                        HttpResponse.BodySubscribers.fromSubscriber(collector), ignored -> collector.result());
            });
            if (response.statusCode() / 100 != 2) {
                throw new StageTransportException(response.statusCode());
            }
            if (response.body() == BoundedCollector.OVERSIZE) {
                throw new StageProtocolException("agent reply exceeds " + maxResponseBytes + " bytes", 0, null);
            }
            return new String(response.body(), StandardCharsets.UTF_8);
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
            var data = Payloads.firstPayload(message.parts());
            if (data.isPresent()) {
                return data.get();
            }
        }
        throw new StageProtocolException("agent reply has no structured data part", 0, null);
    }

    /** Collects a response body up to a cap; past it, further bytes are dropped and the result is {@link #OVERSIZE}. */
    private static final class BoundedCollector implements Flow.Subscriber<List<ByteBuffer>> {

        /** Marker result for a body larger than the cap (compared by identity). */
        static final byte[] OVERSIZE = new byte[0];

        private final int max;
        private ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private volatile byte[] result;

        BoundedCollector(int max) {
            this.max = max;
        }

        byte[] result() {
            return result;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer bytes : buffers) {
                if (buffer != null && buffer.size() + bytes.remaining() > max) {
                    buffer = null;
                }
                if (buffer != null) {
                    byte[] chunk = new byte[bytes.remaining()];
                    bytes.get(chunk);
                    buffer.writeBytes(chunk);
                }
            }
        }

        @Override
        public void onError(Throwable error) {
            buffer = null;
        }

        @Override
        public void onComplete() {
            result = buffer == null ? OVERSIZE : buffer.toByteArray();
        }
    }
}
