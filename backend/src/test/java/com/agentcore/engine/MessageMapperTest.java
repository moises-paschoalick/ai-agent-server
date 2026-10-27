package com.agentcore.engine;

import com.agentcore.memory.StoredMessage;
import com.agentcore.memory.ToolCall;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MessageMapperTest {

    private static final ToolCall CALL = new ToolCall("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}");

    private final List<StoredMessage> history = List.of(
            StoredMessage.user("t", "status?"),
            StoredMessage.assistantToolCalls("t", "", List.of(CALL), "turn", null, null),
            StoredMessage.toolResult("t", CALL, "shipped", "turn", null),
            StoredMessage.assistantText("t", "Foi enviado.", null, null));

    @Test
    void mapsEveryKindInOrder() {
        List<ChatMessage> messages = MessageMapper.toChatMessages("Seja breve.", history);

        assertThat(messages).hasSize(5);
        assertThat(((SystemMessage) messages.get(0)).text()).isEqualTo("Seja breve.");
        assertThat(((UserMessage) messages.get(1)).singleText()).isEqualTo("status?");

        AiMessage toolTurn = (AiMessage) messages.get(2);
        assertThat(toolTurn.toolExecutionRequests()).singleElement().satisfies(r -> {
            assertThat(r.id()).isEqualTo("call_1");
            assertThat(r.name()).isEqualTo("get_order_status");
            assertThat(r.arguments()).isEqualTo("{\"order_id\":\"A-1001\"}");
        });

        ToolExecutionResultMessage result = (ToolExecutionResultMessage) messages.get(3);
        assertThat(result.id()).isEqualTo("call_1");
        assertThat(result.toolName()).isEqualTo("get_order_status");
        assertThat(result.text()).isEqualTo("shipped");

        assertThat(((AiMessage) messages.get(4)).text()).isEqualTo("Foi enviado.");
    }

    @Test
    void noSystemMessageWithoutInstructions() {
        assertThat(MessageMapper.toChatMessages(null, history).getFirst()).isInstanceOf(UserMessage.class);
        assertThat(MessageMapper.toChatMessages("  ", history).getFirst()).isInstanceOf(UserMessage.class);
    }
}
