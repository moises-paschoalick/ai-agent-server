package com.agentcore.memory;

import com.agentcore.errors.NotFoundException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConversationStoreTest {

    private final ConversationStore store = new ConversationStore();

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
}
