package com.investmentadvisor.a2a;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.a2aproject.sdk.server.agentexecution.RequestContext;
import org.a2aproject.sdk.server.tasks.AgentEmitter;
import org.a2aproject.sdk.spec.DataPart;
import org.a2aproject.sdk.spec.InternalError;
import org.a2aproject.sdk.spec.InvalidParamsError;
import org.a2aproject.sdk.spec.Message;
import org.a2aproject.sdk.spec.Part;
import org.a2aproject.sdk.spec.TextPart;
import org.a2aproject.sdk.spec.UnsupportedOperationError;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Uses Mockito's inline mock maker (loaded as a javaagent) on SDK classes and on an interface: STK-5 item 4 on Java 25.
 */
@Tag("REQ-STK-5")
@Tag("REQ-STK-4")
class StageAgentExecutorTest {

    /** Jackson cannot serialize this: its accessor throws. */
    public record Unserializable(String value) {
        @Override
        public String value() {
            throw new IllegalStateException("no");
        }
    }

    private final AgentSpec spec = new AgentSpec("research", "d", "1", List.of(new AgentSpec.Skill("research.find", "Find", "d")));
    private final StageHandler handler = mock(StageHandler.class);
    private final AgentEmitter emitter = mock(AgentEmitter.class);
    private final RequestContext context = mock(RequestContext.class);
    private final StageAgentExecutor executor = new StageAgentExecutor(spec, handler);

    private void incoming(Map<String, Object> metadata, Part<?>... parts) {
        when(context.getMessage()).thenReturn(Message.builder().role(Message.Role.ROLE_USER).messageId("m1")
                .parts(parts).metadata(metadata).build());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void passesTheRequestMapToTheHandlerAndRepliesWithItsAnswerAsADataPart() {
        incoming(Map.of("skillId", "research.find"), Payloads.toPart(Map.of("sessionId", "s-1", "stage", "research")));
        when(handler.handle(any(), any())).thenReturn(Map.of("status", "ok"));

        executor.execute(context, emitter);

        verify(handler).handle("research.find", Map.of("sessionId", "s-1", "stage", "research"));
        ArgumentCaptor<List> reply = ArgumentCaptor.forClass(List.class);
        verify(emitter).sendMessage(reply.capture());
        assertThat(Payloads.firstPayload(reply.getValue())).contains(Map.of("status", "ok"));
    }

    @Test
    void aMissingOrUnknownSkillIsInvalidParamsAndNeverReachesTheHandler() {
        incoming(Map.of("skillId", "admin.shell"), Payloads.toPart(Map.of()));
        assertThatThrownBy(() -> executor.execute(context, emitter)).isInstanceOf(InvalidParamsError.class);
        incoming(Map.of(), Payloads.toPart(Map.of()));
        assertThatThrownBy(() -> executor.execute(context, emitter)).isInstanceOf(InvalidParamsError.class);
        incoming(Map.of("skillId", 42), Payloads.toPart(Map.of()));
        assertThatThrownBy(() -> executor.execute(context, emitter)).isInstanceOf(InvalidParamsError.class);
        when(context.getMessage()).thenReturn(null);
        assertThatThrownBy(() -> executor.execute(context, emitter)).isInstanceOf(InvalidParamsError.class);
        verifyNoInteractions(handler);
    }

    @Test
    void aMessageWithoutAStructuredPartIsInvalidParams() {
        incoming(Map.of("skillId", "research.find"), new TextPart("just text"));
        assertThatThrownBy(() -> executor.execute(context, emitter)).isInstanceOf(InvalidParamsError.class);
        incoming(Map.of("skillId", "research.find"), new DataPart("a bare string, not an object"));
        assertThatThrownBy(() -> executor.execute(context, emitter)).isInstanceOf(InvalidParamsError.class);
        verifyNoInteractions(handler);
    }

    @Test
    void aFailingHandlerBecomesAnOpaqueInternalError() {
        incoming(Map.of("skillId", "research.find"), Payloads.toPart(Map.of()));
        when(handler.handle(any(), any())).thenThrow(new IllegalStateException("secret detail"));
        assertThatThrownBy(() -> executor.execute(context, emitter))
                .isInstanceOf(InternalError.class)
                .hasMessageNotContaining("secret");
    }

    @Test
    void aNullOrUnserializableResponseIsAnOpaqueInternalErrorNotASuccessReply() {
        incoming(Map.of("skillId", "research.find"), Payloads.toPart(Map.of()));
        when(handler.handle(any(), any())).thenReturn(null);
        assertThatThrownBy(() -> executor.execute(context, emitter)).isInstanceOf(InternalError.class);
        when(handler.handle(any(), any())).thenReturn(Map.of("bad", new Unserializable("x")));
        assertThatThrownBy(() -> executor.execute(context, emitter)).isInstanceOf(InternalError.class);
        verifyNoInteractions(emitter);
    }

    @Test
    void aDataPartWithoutTheJsonKeyOrWithBrokenJsonIsInvalidParams() {
        incoming(Map.of("skillId", "research.find"), new DataPart(Map.of("sessionId", "legacy-shape")));
        assertThatThrownBy(() -> executor.execute(context, emitter)).isInstanceOf(InvalidParamsError.class);
        incoming(Map.of("skillId", "research.find"), new DataPart(Map.of("json", "{broken")));
        assertThatThrownBy(() -> executor.execute(context, emitter)).isInstanceOf(InvalidParamsError.class);
    }

    @Test
    void cancelIsUnsupported() {
        assertThatThrownBy(() -> executor.cancel(context, emitter)).isInstanceOf(UnsupportedOperationError.class);
    }
}
