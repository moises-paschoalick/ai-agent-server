package com.agentcore.memory;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StoredMessageTest {

    private static final ToolCall CALL = new ToolCall("call_1", "get_weather", "{\"city\":\"Campinas\"}");

    @Test
    void visibilityByKind() {
        assertThat(StoredMessage.user("t", "oi").visible()).isTrue();
        assertThat(StoredMessage.assistantText("t", "olá", null, null).visible()).isTrue();
        assertThat(StoredMessage.assistantText("t", "", null, null).visible()).isFalse();
        assertThat(StoredMessage.assistantToolCalls("t", "vou checar", List.of(CALL), "turn", null, null).visible()).isFalse();
        assertThat(StoredMessage.toolResult("t", CALL, "ok", "turn", null).visible()).isFalse();
    }

    @Test
    void idsAndToolResultFields() {
        StoredMessage result = StoredMessage.toolResult("t", CALL, "20C", "turn", "run_1");

        assertThat(result.id()).matches("^msg_[A-Za-z0-9]{24}$");
        assertThat(result.toolCallId()).isEqualTo("call_1");
        assertThat(result.toolName()).isEqualTo("get_weather");
        assertThat(result.runId()).isEqualTo("run_1");
        assertThat(result.createdAt()).isPositive();
    }

    @Test
    void argumentsAreKeptExactly() {
        StoredMessage message = StoredMessage.assistantToolCalls("t", null, List.of(CALL), "turn", null, null);
        assertThat(message.toolCalls().getFirst().argumentsJson()).isEqualTo("{\"city\":\"Campinas\"}");
        assertThat(message.content()).isEmpty();
    }
}
