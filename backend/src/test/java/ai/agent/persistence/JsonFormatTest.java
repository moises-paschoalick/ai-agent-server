package ai.agent.persistence;

import ai.agent.memory.MessageImage;
import ai.agent.media.MediaKind;
import ai.agent.memory.MessageFile;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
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
    void runWithoutOriginReadsAsNull() {
        String beforeOrigin = """
                {"id":"run_1","threadId":"thread_1","assistantId":"asst_1","createdAt":1793000000,"status":"completed",
                 "requiredToolCalls":[],"model":"stub:m","tools":[],"metadata":{"source":"playground","user_message_id":"msg_1"},
                 "usage":{"promptTokens":1,"completionTokens":2,"totalTokens":3},"parallelToolCalls":true}
                """;

        ai.agent.runs.Run run = Json.read(beforeOrigin, ai.agent.runs.Run.class);
        assertThat(run.origin()).isNull();
        assertThat(run.entry()).isNull();
        assertThat(run.caller()).isNull();
        assertThat(run.userMessageId()).isNull();
        assertThat(run.metadata()).containsEntry("source", "playground");
    }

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
                null, null, "turn_1", "run_1", "asst_1", 1_793_000_000L, Map.of("k", "v"), List.of(), List.of(), null));
    }

    @Test
    void storedMessageWithAnIncompleteReasonAndAFieldOfALaterVersion() {
        String v4 = """
                {"id":"msg_5","threadId":"thread_1","role":"ASSISTANT","content":"Era uma","toolCalls":[],"runId":"run_1",
                 "createdAt":1793000000,"metadata":{},"images":[],"files":[],"incompleteReason":"run_cancelled","addedLater":{"a":1}}
                """;

        StoredMessage message = Json.read(v4, StoredMessage.class);
        assertThat(message.interrupted()).isTrue();
        assertThat(Json.read(Json.write(message), StoredMessage.class)).isEqualTo(message);
    }

    @Test
    void storedMessageWithFiles() {
        String v3 = """
                {"id":"msg_4","threadId":"thread_1","role":"USER","content":"","toolCalls":[],"createdAt":1793000000,"metadata":{},"images":[],
                 "files":[{"name":"nota.pdf","kind":"DOCUMENT","mimeType":"application/pdf","mediaId":"med_1","text":"Total"}]}
                """;

        StoredMessage message = Json.read(v3, StoredMessage.class);
        assertThat(message.files()).containsExactly(new MessageFile("nota.pdf", MediaKind.DOCUMENT, "application/pdf", "med_1", "Total"));
        assertThat(Json.read(Json.write(message), StoredMessage.class)).isEqualTo(message);
    }

    @Test
    void storedMessageWithImages() {
        String v2 = """
                {"id":"msg_3","threadId":"thread_1","role":"USER","content":"o que é isto?","toolCalls":[],
                 "toolCallId":null,"toolName":null,"turnId":null,"runId":null,"assistantId":null,
                 "createdAt":1793000000,"metadata":{},"images":[{"mimeType":"image/png","data":"iVBORw0KGgo="}]}
                """;

        StoredMessage read = Json.read(v2, StoredMessage.class);
        assertThat(read.images()).containsExactly(new MessageImage("image/png", "iVBORw0KGgo="));
        assertThat(Json.read(Json.write(read), StoredMessage.class)).isEqualTo(read);
    }

    @Test
    void storedMessageWithMediaReferences() {
        StoredMessage message = StoredMessage.user("thread_1", "e isto?",
                List.of(MessageImage.stored("image/png", "med_1"), MessageImage.stored("image/jpeg", "med_2")));

        String json = Json.write(message);

        assertThat(json).contains("\"mediaId\":\"med_1\"").doesNotContain("\"stored\"").doesNotContain("base64");
        assertThat(Json.read(json, StoredMessage.class)).isEqualTo(message);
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
        assertThat(read.images()).isEmpty();
    }

    @Test
    void writtenMessageHasNoDerivedFields() {
        assertThat(Json.write(StoredMessage.user("thread_1", "oi"))).doesNotContain("visible");
    }

    @Test
    void aChannelSavedBeforeTheFailureTextCouldBeTurnedOffSendsIt() {
        String v1 = """
                {"id":"chn_1","createdAt":1793000000,"name":"Canal","botId":1,"botUsername":"bot","encryptedToken":"x","assistantId":"asst_1",
                 "requiredGroupId":null,"refusalText":"recusa","failureText":"falha","active":true}
                """;

        ai.agent.channels.Channel channel = Json.read(v1, ai.agent.channels.Channel.class);
        assertThat(channel.sendFailureText()).isTrue();
        assertThat(channel.type()).isEqualTo(ai.agent.channels.ChannelType.TELEGRAM);
        assertThat(channel.whatsapp()).isNull();
        assertThat(Json.read(Json.write(channel.withSendFailureText(false)), ai.agent.channels.Channel.class).sendFailureText()).isFalse();
    }
}
