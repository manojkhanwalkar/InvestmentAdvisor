package com.investmentadvisor.llm;

import static org.assertj.core.api.Assertions.assertThat;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * STK-5 item 2: a LangChain4j {@link ChatModel} stub returns structured JSON that parses into a Java record, on
 * Java 25. No model, no network (C-1, C-3); the real scripted stub is built in a later PR (TST-2).
 */
@Tag("REQ-STK-5")
@Tag("REQ-TST-2")
class StubChatModelJsonTest {

    /** The shape the stub is asked for; synthetic data only. */
    record Classification(String intent, double confidence) {
    }

    /** A fixed-reply model: the smallest possible stand-in for the scripted stub. */
    private static ChatModel replying(String reply) {
        return new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder().aiMessage(AiMessage.from(reply)).build();
            }
        };
    }

    @Test
    void parsesTheStructuredReplyIntoARecord() {
        var model = replying("{\"intent\":\"risk_profile\",\"confidence\":0.92}");

        String reply = model.chat("Classify: I am saving for retirement");
        var parsed = JsonMapper.builder().build().readValue(reply, Classification.class);

        assertThat(parsed).isEqualTo(new Classification("risk_profile", 0.92));
    }
}
