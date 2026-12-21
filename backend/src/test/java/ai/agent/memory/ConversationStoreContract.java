package ai.agent.memory;

import ai.agent.errors.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What every {@link ConversationStore} does, whatever the storage. {@link #reopen()} reads the same
 * data through a new instance, as after a restart.
 */
public abstract class ConversationStoreContract {

    protected ConversationStore store;

    /** An empty store. */
    protected abstract ConversationStore fresh();

    /** A new instance over the data of the last {@link #fresh()} (the same instance in memory). */
    protected abstract ConversationStore reopen();

    @BeforeEach
    void open() {
        store = fresh();
    }

    private static ToolCall call(String id) {
        return new ToolCall(id, "get_order_status", "{}");
    }

    @Test
    void unknownConversationIsNotFound() {
        assertThatThrownBy(() -> store.messages("thread_x")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> store.append("thread_x", StoredMessage.user("thread_x", "oi"))).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> store.delete("thread_x")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void messagesIsADefensiveCopy() {
        String id = store.create();
        List<StoredMessage> snapshot = store.messages(id);
        store.append(id, StoredMessage.user(id, "oi"));

        assertThat(snapshot).isEmpty();
        assertThat(store.messages(id)).hasSize(1);
    }

    @Test
    void pendingComesOnlyFromTheLastToolCallMessage() {
        String id = store.create();
        store.append(id, StoredMessage.assistantToolCalls(id, "", List.of(call("call_old")), "t1", null, null));
        store.append(id, StoredMessage.user(id, "oi"));
        store.append(id, StoredMessage.assistantToolCalls(id, "", List.of(call("call_a"), call("call_b")), "t2", null, null));
        store.append(id, StoredMessage.toolResult(id, call("call_a"), "ok", "t2", null));

        assertThat(store.pendingToolCalls(id)).extracting(ToolCall::id).containsExactly("call_b");
    }

    @Test
    void closePendingRecordsNotExecutedResults() {
        String id = store.create();
        store.append(id, StoredMessage.assistantToolCalls(id, "", List.of(call("call_a"), call("call_b")), "t1", null, null));

        store.closePendingToolCalls(id, "Tool call not executed.");

        assertThat(store.pendingToolCalls(id)).isEmpty();
        List<StoredMessage> tail = store.messages(id).subList(1, 3);
        assertThat(tail).extracting(StoredMessage::toolCallId).containsExactly("call_a", "call_b");
        assertThat(tail).extracting(StoredMessage::content).containsOnly("Tool call not executed.");
        assertThat(tail).extracting(StoredMessage::turnId).containsOnly("t1");
    }

    @Test
    void closeWithoutPendingDoesNothing() {
        String id = store.create();
        store.append(id, StoredMessage.user(id, "oi"));
        store.closePendingToolCalls(id, "x");
        assertThat(store.messages(id)).hasSize(1);
    }

    @Test
    void threadInfoKeepsCreationTimeAndMetadata() {
        String id = store.create(Map.of("user", "u-1"));

        ConversationStore.ThreadInfo info = store.thread(id);
        assertThat(info.createdAt()).isPositive();
        assertThat(info.metadata()).containsEntry("user", "u-1");

        assertThat(store.setMetadata(id, Map.of("k", "v")).metadata()).containsOnly(Map.entry("k", "v"));
        assertThat(store.create()).satisfies(plain -> assertThat(store.thread(plain).metadata()).isEmpty());
        assertThatThrownBy(() -> store.thread("thread_x")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void messageMetadataIsKept() {
        String id = store.create();
        store.append(id, StoredMessage.user(id, "oi").withMetadata(Map.of("source", "test")));
        assertThat(store.messages(id).getFirst().metadata()).containsEntry("source", "test");
        assertThat(StoredMessage.user(id, "x").metadata()).isEmpty();
    }

    @Test
    void everyMessageFieldRoundTripsInOrder() {
        String id = store.create();
        StoredMessage user = StoredMessage.user(id, "qual o status do pedido A-1001?").withMetadata(Map.of("source", "front"));
        StoredMessage calls = StoredMessage.assistantToolCalls(id, "vou consultar",
                List.of(new ToolCall("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}"), call("call_2")),
                "turn_1", "run_1", "asst_1");
        StoredMessage result = StoredMessage.toolResult(id, new ToolCall("call_1", "get_order_status", "{}"), "shipped", "turn_1", "run_1");
        StoredMessage answer = StoredMessage.assistantText(id, "Enviado.", "run_1", "asst_1");
        List.of(user, calls, result, answer).forEach(m -> store.append(id, m));

        assertThat(reopen().messages(id)).containsExactly(user, calls, result, answer);
    }

    @Test
    void theReasonOfAnIncompleteAnswerIsKept() {
        String id = store.create();
        store.append(id, StoredMessage.assistantText(id, "Era uma", null, null).incomplete(StoredMessage.RUN_CANCELLED));
        store.append(id, StoredMessage.assistantText(id, "inteira", null, null));

        assertThat(reopen().messages(id)).extracting(StoredMessage::incompleteReason).containsExactly("run_cancelled", null);
    }

    @Test
    void manyMessagesInTheSameSecondKeepTheirOrder() {
        String id = store.create();
        for (int i = 0; i < 30; i++) {
            store.append(id, StoredMessage.user(id, "m" + i));
        }

        assertThat(reopen().messages(id)).extracting(StoredMessage::content)
                .containsExactlyElementsOf(java.util.stream.IntStream.range(0, 30).mapToObj(i -> "m" + i).toList());
    }

    @Test
    void appendToolResultUsesTheTurnThatRequestedIt() {
        String id = store.create();
        store.append(id, StoredMessage.assistantToolCalls(id, "", List.of(call("call_a"), call("call_b")), "t9", null, "asst_9"));

        store.appendToolResult(id, call("call_a"), "ok");

        assertThat(store.messages(id).getLast()).satisfies(m -> {
            assertThat(m.role()).isEqualTo(StoredMessage.Role.TOOL);
            assertThat(m.toolCallId()).isEqualTo("call_a");
            assertThat(m.turnId()).isEqualTo("t9");
        });
        assertThat(store.pendingToolCalls(id)).extracting(ToolCall::id).containsExactly("call_b");
        assertThat(store.toolCallAssistant(id)).isEqualTo("asst_9");
    }

    @Test
    void toolRoundsCountOnlySinceTheLastUserMessage() {
        String id = store.create();
        store.append(id, StoredMessage.assistantToolCalls(id, "", List.of(call("c0")), "t0", null, null));
        store.append(id, StoredMessage.user(id, "oi"));
        store.append(id, StoredMessage.assistantToolCalls(id, "", List.of(call("c1")), "t1", null, null));
        store.append(id, StoredMessage.toolResult(id, call("c1"), "r", "t1", null));
        store.append(id, StoredMessage.assistantToolCalls(id, "", List.of(call("c2")), "t2", null, null));

        assertThat(store.toolRoundsSinceLastUserMessage(id)).isEqualTo(2);
        assertThat(store.toolCallAssistant(store.create())).isNull();
    }

    @Test
    void summariesShowTitleCountAndLastAssistantNewestFirst() {
        String older = store.create();
        store.append(older, StoredMessage.user(older, "x".repeat(100)));
        store.append(older, StoredMessage.assistantText(older, "a", null, "asst_old"));
        String empty = store.create();

        List<ConversationStore.ThreadSummary> summaries = reopen().summaries();

        assertThat(summaries).extracting(ConversationStore.ThreadSummary::id).containsExactlyInAnyOrder(older, empty);
        ConversationStore.ThreadSummary summary = summaries.stream().filter(s -> s.id().equals(older)).findFirst().orElseThrow();
        assertThat(summary.title()).hasSize(ConversationHistory.TITLE_LENGTH);
        assertThat(summary.messageCount()).isEqualTo(2);
        assertThat(summary.assistantId()).isEqualTo("asst_old");
        assertThat(summaries).isSortedAccordingTo(ConversationHistory.SUMMARY_ORDER);
        assertThat(summaries.stream().filter(s -> s.id().equals(empty)).findFirst().orElseThrow().title()).isNull();
    }

    @Test
    void deleteRemovesOnlyThatThread() {
        String gone = store.create();
        store.append(gone, StoredMessage.user(gone, "oi"));
        String kept = store.create();
        store.append(kept, StoredMessage.user(kept, "oi"));

        store.delete(gone);

        ConversationStore reopened = reopen();
        assertThat(reopened.exists(gone)).isFalse();
        assertThat(reopened.ids()).containsExactly(kept);
        assertThat(reopened.messages(kept)).hasSize(1);
        assertThatThrownBy(() -> reopened.messages(gone)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> reopened.toolCallAssistant(gone)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> reopened.setMetadata(gone, Map.of())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void threadInfoSurvivesAReopen() {
        String id = store.create(Map.of("user", "u-1", "channel", "node-red"));

        ConversationStore.ThreadInfo info = reopen().thread(id);
        assertThat(info).isEqualTo(store.thread(id));
        assertThat(info.metadata()).containsOnly(Map.entry("user", "u-1"), Map.entry("channel", "node-red"));
    }

    @Test
    protected void userMessageKeepsItsImagesAfterReopening() {
        String id = store.create();
        List<MessageImage> images = List.of(new MessageImage("image/png", "iVBORw0KGgo="), new MessageImage("image/jpeg", "/9j/4AAQ"));
        store.append(id, StoredMessage.user(id, "", images));

        List<StoredMessage> messages = reopen().messages(id);
        assertThat(messages).singleElement().satisfies(m -> {
            assertThat(m.content()).isEmpty();
            assertThat(m.images()).isEqualTo(images);
        });
    }

    @Test
    void threadStartedWithOnlyAnImageIsTitledImage() {
        String id = store.create();
        store.append(id, StoredMessage.user(id, "", List.of(new MessageImage("image/png", "iVBORw0KGgo="))));
        store.append(id, StoredMessage.user(id, "e agora?"));

        assertThat(reopen().summaries()).filteredOn(s -> s.id().equals(id)).singleElement()
                .satisfies(s -> assertThat(s.title()).isEqualTo("[image]"));
    }
}
