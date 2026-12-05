package com.investmentadvisor.a2a;

import static org.a2aproject.sdk.server.ServerCallContext.TRANSPORT_KEY;
import static org.a2aproject.sdk.transport.jsonrpc.context.JSONRPCContextKeys.HEADERS_KEY;
import static org.a2aproject.sdk.transport.jsonrpc.context.JSONRPCContextKeys.METHOD_NAME_KEY;

import com.google.gson.JsonParseException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.a2aproject.sdk.common.A2AHeaders;
import org.a2aproject.sdk.grpc.utils.JSONRPCUtils;
import org.a2aproject.sdk.grpc.utils.ProtoUtils;
import org.a2aproject.sdk.jsonrpc.common.json.InvalidParamsJsonMappingException;
import org.a2aproject.sdk.jsonrpc.common.json.JsonMappingException;
import org.a2aproject.sdk.jsonrpc.common.json.JsonProcessingException;
import org.a2aproject.sdk.jsonrpc.common.json.JsonUtil;
import org.a2aproject.sdk.jsonrpc.common.json.MethodNotFoundJsonMappingException;
import org.a2aproject.sdk.jsonrpc.common.wrappers.A2ARequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.SendMessageRequest;
import org.a2aproject.sdk.jsonrpc.common.wrappers.SendMessageResponse;
import org.a2aproject.sdk.server.ServerCallContext;
import org.a2aproject.sdk.server.auth.UnauthenticatedUser;
import org.a2aproject.sdk.spec.A2AError;
import org.a2aproject.sdk.spec.InternalError;
import org.a2aproject.sdk.spec.InvalidParamsError;
import org.a2aproject.sdk.spec.InvalidRequestError;
import org.a2aproject.sdk.spec.JSONParseError;
import org.a2aproject.sdk.spec.MethodNotFoundError;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.a2aproject.sdk.spec.UnsupportedOperationError;
import org.a2aproject.sdk.transport.jsonrpc.handler.JSONRPCHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * A2A JSON-RPC over Spring MVC (A-1): the SDK's reference servers are Quarkus/CDI, so this thin controller hands
 * requests to the SDK's {@link JSONRPCHandler}. Only blocking {@code SendMessage} is offered; every other method is
 * answered with a JSON-RPC {@code UnsupportedOperation} error. Any malformed request gets a JSON-RPC error with HTTP
 * 200, never a 500 or a stack trace.
 */
@RestController
class A2aJsonRpcController {

    private static final Logger log = LoggerFactory.getLogger(A2aJsonRpcController.class);

    private final Supplier<JSONRPCHandler> handler;

    A2aJsonRpcController(Supplier<JSONRPCHandler> handler) {
        this.handler = handler;
    }

    /** The public Agent Card (CON-4). */
    @GetMapping(path = ServiceTokenFilter.AGENT_CARD_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<String> agentCard() throws JsonProcessingException {
        return ResponseEntity.ok(JsonUtil.toJson(handler.get().getAgentCard()));
    }

    /** The JSON-RPC endpoint. */
    @PostMapping(path = "/", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<String> jsonRpc(@RequestBody String body, HttpServletRequest http) {
        return ResponseEntity.ok(dispatch(body, http));
    }

    private String dispatch(String body, HttpServletRequest http) {
        try {
            A2ARequest<?> request = JSONRPCUtils.parseRequestBody(body, null);
            if (request instanceof SendMessageRequest send) {
                SendMessageResponse response = handler.get().onMessageSend(send, callContext(http, request.getMethod()));
                if (response.getError() != null) {
                    return JSONRPCUtils.toJsonRPCErrorResponse(response.getId(), response.getError());
                }
                return JSONRPCUtils.toJsonRPCResultResponse(
                        response.getId(), ProtoUtils.ToProto.taskOrMessage(response.getResult()));
            }
            return JSONRPCUtils.toJsonRPCErrorResponse(request.getId(), new UnsupportedOperationError());
        } catch (A2AError e) {
            return JSONRPCUtils.toJsonRPCErrorResponse(null, e);
        } catch (InvalidParamsJsonMappingException e) {
            return JSONRPCUtils.toJsonRPCErrorResponse(e.getId(), new InvalidParamsError("Invalid params"));
        } catch (MethodNotFoundJsonMappingException e) {
            return JSONRPCUtils.toJsonRPCErrorResponse(e.getId(), new MethodNotFoundError(null, "Method not found", null));
        } catch (JsonMappingException e) {
            return JSONRPCUtils.toJsonRPCErrorResponse(null, new InvalidRequestError(null, "Invalid request", null));
        } catch (JsonProcessingException | JsonParseException e) {
            return JSONRPCUtils.toJsonRPCErrorResponse(null, new JSONParseError("Parse error"));
        } catch (RuntimeException e) {
            log.error("A2A request failed error={}", e.getClass().getSimpleName());
            return JSONRPCUtils.toJsonRPCErrorResponse(null, new InternalError("Internal error"));
        }
    }

    private static ServerCallContext callContext(HttpServletRequest http, String method) {
        // Only protocol headers are forwarded; never the Authorization header.
        Map<String, String> headers = new HashMap<>();
        String contentType = http.getHeader("Content-Type");
        if (contentType != null) {
            headers.put("Content-Type", contentType);
        }
        Map<String, Object> state = new HashMap<>();
        state.put(HEADERS_KEY, headers);
        state.put(METHOD_NAME_KEY, method);
        state.put(TRANSPORT_KEY, TransportProtocol.JSONRPC);
        return new ServerCallContext(UnauthenticatedUser.INSTANCE, state, Set.of(), http.getHeader(A2AHeaders.A2A_VERSION));
    }
}
