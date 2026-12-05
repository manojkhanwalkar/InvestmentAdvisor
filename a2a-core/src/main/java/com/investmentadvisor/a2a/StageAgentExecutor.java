package com.investmentadvisor.a2a;

import java.util.List;
import java.util.Map;
import org.a2aproject.sdk.server.agentexecution.AgentExecutor;
import org.a2aproject.sdk.server.agentexecution.RequestContext;
import org.a2aproject.sdk.server.tasks.AgentEmitter;
import org.a2aproject.sdk.spec.A2AError;
import org.a2aproject.sdk.spec.InternalError;
import org.a2aproject.sdk.spec.InvalidParamsError;
import org.a2aproject.sdk.spec.Message;
import org.a2aproject.sdk.spec.Part;
import org.a2aproject.sdk.spec.UnsupportedOperationError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Bridges the SDK's {@link AgentExecutor} to a {@link StageHandler}: reads the data part of the incoming message,
 * calls the handler and replies with a message holding the response as a data part.
 *
 * <p>A missing skill, an unknown skill or a missing data part becomes an {@code InvalidParams} JSON-RPC error, and a
 * handler failure becomes {@code InternalError} with no detail, so a caller never sees a stack trace or a crash.
 * Only the skill id and the error class are logged, never the payload (PRV-2).
 */
public final class StageAgentExecutor implements AgentExecutor {

    private static final Logger log = LoggerFactory.getLogger(StageAgentExecutor.class);

    private final AgentSpec spec;
    private final StageHandler handler;

    /** Creates the executor for an agent's declared skills and its handler. */
    public StageAgentExecutor(AgentSpec spec, StageHandler handler) {
        this.spec = spec;
        this.handler = handler;
    }

    @Override
    public void execute(RequestContext context, AgentEmitter emitter) throws A2AError {
        Message message = context.getMessage();
        String skillId = skillId(message);
        if (skillId == null || !spec.hasSkill(skillId)) {
            throw new InvalidParamsError("unknown or missing skill");
        }
        Map<String, Object> request = requestPayload(message);
        Part<?> reply;
        try {
            Map<String, Object> response = handler.handle(skillId, request);
            if (response == null) {
                throw new IllegalStateException("handler returned no response");
            }
            reply = Payloads.toPart(response);
        } catch (RuntimeException e) {
            log.error("stage handler failed skill={} error={}", skillId, e.getClass().getSimpleName());
            throw new InternalError("internal error");
        }
        emitter.sendMessage(List.<Part<?>>of(reply));
    }

    @Override
    public void cancel(RequestContext context, AgentEmitter emitter) throws A2AError {
        throw new UnsupportedOperationError();
    }

    private static String skillId(Message message) {
        Map<String, Object> metadata = message == null ? null : message.metadata();
        return metadata != null && metadata.get(StageClient.SKILL_METADATA_KEY) instanceof String s ? s : null;
    }

    private static Map<String, Object> requestPayload(Message message) {
        return Payloads.firstPayload(message.parts())
                .orElseThrow(() -> new InvalidParamsError("message needs a structured data part"));
    }
}
