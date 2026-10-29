package com.agentcore.persistence;

import com.agentcore.memory.StoredMessage;
import com.agentcore.memory.ToolCall;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Rows written by earlier versions must still be read: these JSON texts are frozen. A change that
 * breaks one of them needs a data migration, not an edit of the text.
 */
class JsonFormatTest {

    @Test
    void storedMessageV1() {
        String v1 = """
                {"id":"msg_1","threadId":"thread_1","role":"ASSISTANT","content":"",
                 "toolCalls":[{"id":"call_1","name":"get_order_status","argumentsJson":"{\\"order_id\\":\\"A-1001\\"}"}],
                 "toolCallId":null,"toolName":null,"turnId":"turn_1","runId":"run_1","assistantId":"asst_1",
                 "createdAt":1793000000,"metadata":{"k":"v"}}
                """;

        assertThat(Json.read(v1, StoredMessage.class)).isEqualTo(new StoredMessage("msg_1", "thread_1",
                StoredMessage.Role.ASSISTANT, "", List.of(new ToolCall("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}")),
                null, null, "turn_1", "run_1", "asst_1", 1_793_000_000L, Map.of("k", "v")));
    }

    @Test
    void unknownFieldsAreIgnoredAndMissingOnesAreEmpty() {
        String future = """
                {"id":"msg_2","threadId":"thread_1","role":"USER","content":"oi","createdAt":1,"addedLater":true}
                """;

        StoredMessage read = Json.read(future, StoredMessage.class);
        assertThat(read.content()).isEqualTo("oi");
        assertThat(read.toolCalls()).isEmpty();
        assertThat(read.metadata()).isEmpty();
    }

    @Test
    void writtenMessageHasNoDerivedFields() {
        assertThat(Json.write(StoredMessage.user("thread_1", "oi"))).doesNotContain("visible");
    }
}
