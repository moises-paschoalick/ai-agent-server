package com.agentcore.support;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContractValidatorTest {

    private static final String THREAD = """
            {"id":"thread_abcdefghijklmnopqrstuvwx","object":"thread","created_at":1700000000,"metadata":{"k":"v"},"tool_resources":{}}""";

    private static final String REQUIRES_ACTION = """
            {"id":"run_abcdefghijklmnopqrstuvwx","object":"thread.run","created_at":1,"thread_id":"thread_abcdefghijklmnopqrstuvwx",
             "assistant_id":"asst_abcdefghijklmnopqrstuvwx","status":"requires_action",
             "required_action":{"type":"submit_tool_outputs","submit_tool_outputs":{"tool_calls":[
               {"id":"call_1","type":"function","function":{"name":"get_order_status","arguments":%s}}]}},
             "last_error":null,"expires_at":2,"started_at":1,"cancelled_at":null,"failed_at":null,"completed_at":null,
             "incomplete_details":null,"model":"stub:stub-model","instructions":null,"tools":[],"metadata":{},"usage":null,
             "temperature":null,"top_p":null,"max_prompt_tokens":null,"max_completion_tokens":null,
             "truncation_strategy":{"type":"auto","last_messages":null},"response_format":"auto",
             "tool_choice":"auto","parallel_tool_calls":true}""";

    @ParameterizedTest
    @ValueSource(strings = {"assistant", "assistant-deleted", "thread", "thread-deleted", "message", "run-queued",
            "run-requires_action", "run-completed", "run-failed", "run-incomplete", "run-cancelled", "run-expired",
            "list", "error", "tool", "usage"})
    void fixturesAreWellFormed(String name) {
        assertThat(ContractValidator.fixtureProblems(name)).isEmpty();
    }

    @Test
    void matchingObjectPasses() {
        assertThatCode(() -> ContractValidator.assertMatches("thread", THREAD)).doesNotThrowAnyException();
        assertThatCode(() -> ContractValidator.assertMatches("run-requires_action",
                REQUIRES_ACTION.formatted("\"{\\\"order_id\\\":\\\"A-1001\\\"}\""))).doesNotThrowAnyException();
    }

    @Test
    void reportsEveryMismatchWithItsPath() {
        String broken = """
                {"id":"thread_short","object":"thread","created_at":"1700000000","tool_resources":{},"extra":1}""";

        assertThatThrownBy(() -> ContractValidator.assertMatches("thread", broken))
                .hasMessageContaining("$.id: expected id:thread, got string \"thread_short\"")
                .hasMessageContaining("$.created_at: expected integer, got string")
                .hasMessageContaining("$.metadata: missing")
                .hasMessageContaining("$.extra: unexpected field");
    }

    @Test
    void nullOnlyWhereAllowed() {
        String nullModel = REQUIRES_ACTION.formatted("\"{}\"").replace("\"model\":\"stub:stub-model\"", "\"model\":null");

        assertThatThrownBy(() -> ContractValidator.assertMatches("run-requires_action", nullModel))
                .hasMessageContaining("$.model: expected string, got null");
    }

    @Test
    void argumentsMustBeAJsonString() {
        assertThatThrownBy(() -> ContractValidator.assertMatches("run-requires_action", REQUIRES_ACTION.formatted("{\"order_id\":\"A-1001\"}")))
                .hasMessageContaining("function.arguments: expected json-string, got object");
        assertThatThrownBy(() -> ContractValidator.assertMatches("run-requires_action", REQUIRES_ACTION.formatted("\"not json\"")))
                .hasMessageContaining("function.arguments: expected json-string");
    }

    @Test
    void listChecksItemsAndEdgeIds() {
        String list = """
                {"object":"list","data":[%s],"first_id":"thread_abcdefghijklmnopqrstuvwx","last_id":"thread_zzzzzzzzzzzzzzzzzzzzzzzz","has_more":false}"""
                .formatted(THREAD);

        assertThatThrownBy(() -> ContractValidator.assertList("thread", list))
                .hasMessageContaining("$.last_id: expected thread_abcdefghijklmnopqrstuvwx, got thread_zzzzzzzzzzzzzzzzzzzzzzzz");
        assertThatCode(() -> ContractValidator.assertList("thread",
                "{\"object\":\"list\",\"data\":[],\"first_id\":null,\"last_id\":null,\"has_more\":false}")).doesNotThrowAnyException();
    }

    @Test
    void emptyArrayFixtureRejectsItems() {
        String message = """
                {"id":"msg_abcdefghijklmnopqrstuvwx","object":"thread.message","created_at":1,"thread_id":"thread_abcdefghijklmnopqrstuvwx",
                 "status":"completed","incomplete_details":null,"completed_at":1,"incomplete_at":null,"role":"user",
                 "content":[{"type":"text","text":{"value":"oi","annotations":[]}}],"assistant_id":null,"run_id":null,
                 "attachments":[{"file_id":"x"}],"metadata":{}}""";

        assertThatThrownBy(() -> ContractValidator.assertMatches("message", message))
                .hasMessageContaining("$.attachments: expected empty array, got 1 items");
    }
}
