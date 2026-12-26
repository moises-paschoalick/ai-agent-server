package ai.agent.dto;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

class ChatReplyJsonTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void messageFormat() {
        String json = mapper.writeValueAsString(ChatReply.MessageReply.of("Olá", new ChatReply.Metadata(12, 5, 30, "gpt", 20, 10,
                new java.math.BigDecimal("0.0011"))));
        assertThat(mapper.readTree(json)).isEqualTo(mapper.readTree(
                "{\"type\":\"message\",\"content\":\"Olá\",\"metadata\":{\"latency_ms\":12,\"ttft_ms\":5,\"total_tokens\":30,\"model\":\"gpt\","
                        + "\"prompt_tokens\":20,\"completion_tokens\":10,\"cost_usd\":0.0011},\"incomplete_reason\":null}"));
    }

    @Test
    void toolCallFormatWithObjectOrStringInput() {
        String asObject = mapper.writeValueAsString(
                ChatReply.ToolCallReply.of("get_order_status", mapper.readTree("{\"order_id\":\"A-1001\"}"), "call_1"));
        assertThat(mapper.readTree(asObject)).isEqualTo(mapper.readTree(
                "{\"type\":\"tool_call\",\"tool\":\"get_order_status\",\"tool_input\":{\"order_id\":\"A-1001\"},\"tool_call_id\":\"call_1\"}"));

        String asString = mapper.writeValueAsString(ChatReply.ToolCallReply.of("t", "not json", "call_2"));
        assertThat(mapper.readTree(asString).get("tool_input").asString()).isEqualTo("not json");
    }

    @Test
    void requestUsesSnakeCase() {
        ChatPromptRequest request = mapper.readValue("{\"conversation_id\":\"thread_1\",\"prompt\":\"oi\"}", ChatPromptRequest.class);
        assertThat(request.conversationId()).isEqualTo("thread_1");
        ToolResultRequest result = mapper.readValue(
                "{\"conversation_id\":\"t\",\"tool_name\":\"n\",\"tool_output\":\"\",\"tool_call_id\":\"c\"}", ToolResultRequest.class);
        assertThat(result.toolOutput()).isEmpty();
        assertThat(result.toolCallId()).isEqualTo("c");
    }
}
