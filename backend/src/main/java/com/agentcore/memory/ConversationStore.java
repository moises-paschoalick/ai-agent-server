package com.agentcore.memory;

import com.agentcore.common.Ids;
import com.agentcore.errors.NotFoundException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Conversations kept in memory, shared by the sync contract and /v1 threads. Each conversation
 * serializes its own reads and writes, so its history is never left half-written.
 */
@Component
public class ConversationStore {

    /** Thread data shown by /v1 (messages are read separately). */
    public record ThreadInfo(String id, long createdAt, Map<String, String> metadata) {}

    /** One line of GET /threads/summaries; times in epoch seconds. */
    public record ThreadSummary(String id, long createdAt, String assistantId, String title, int messageCount,
                                long lastActivityAt) {}

    static final int TITLE_LENGTH = 80;

    /** The message list doubles as the lock of the conversation. */
    private static final class Conversation {
        final long createdAt = Instant.now().getEpochSecond();
        volatile Map<String, String> metadata;
        final List<StoredMessage> messages = new ArrayList<>();

        Conversation(Map<String, String> metadata) {
            this.metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
        }
    }

    private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();

    public String create() {
        return create(Map.of());
    }

    public String create(Map<String, String> metadata) {
        String id = Ids.newId("thread_");
        conversations.put(id, new Conversation(metadata));
        return id;
    }

    public ThreadInfo thread(String threadId) {
        Conversation conversation = conversation(threadId);
        return new ThreadInfo(threadId, conversation.createdAt, conversation.metadata);
    }

    public ThreadInfo setMetadata(String threadId, Map<String, String> metadata) {
        conversation(threadId).metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
        return thread(threadId);
    }

    public boolean exists(String threadId) {
        return conversations.containsKey(threadId);
    }

    public List<String> ids() {
        return new ArrayList<>(conversations.keySet());
    }

    /** Every thread, most recent activity first. */
    public List<ThreadSummary> summaries() {
        List<ThreadSummary> result = new ArrayList<>();
        conversations.forEach((id, conversation) -> result.add(summary(id, conversation)));
        result.sort(Comparator.comparingLong(ThreadSummary::lastActivityAt)
                .thenComparingLong(ThreadSummary::createdAt).reversed()
                .thenComparing(ThreadSummary::id));
        return result;
    }

    /**
     * The assistant is the last one that answered (a /v1 run or a /chat with assistant_id); threads
     * belong to no assistant. The title is the first user message.
     */
    private static ThreadSummary summary(String id, Conversation conversation) {
        synchronized (conversation.messages) {
            String title = null;
            String lastAssistant = null;
            int count = 0;
            long lastActivity = conversation.createdAt;
            for (StoredMessage message : conversation.messages) {
                if (message.visible()) {
                    count++;
                }
                if (title == null && message.role() == StoredMessage.Role.USER && message.content() != null) {
                    title = message.content().length() > TITLE_LENGTH ? message.content().substring(0, TITLE_LENGTH) : message.content();
                }
                if (message.role() == StoredMessage.Role.ASSISTANT) {
                    lastAssistant = message.assistantId();
                }
                lastActivity = Math.max(lastActivity, message.createdAt());
            }
            return new ThreadSummary(id, conversation.createdAt, lastAssistant, title, count, lastActivity);
        }
    }

    public void delete(String threadId) {
        if (conversations.remove(threadId) == null) {
            throw notFound(threadId);
        }
    }

    public List<StoredMessage> messages(String threadId) {
        List<StoredMessage> history = require(threadId);
        synchronized (history) {
            return List.copyOf(history);
        }
    }

    public void append(String threadId, StoredMessage message) {
        List<StoredMessage> history = require(threadId);
        synchronized (history) {
            history.add(message);
        }
    }

    /** Tool calls of the last assistant message with tool calls that have no result yet. */
    public List<ToolCall> pendingToolCalls(String threadId) {
        List<StoredMessage> history = require(threadId);
        synchronized (history) {
            return pending(history);
        }
    }

    /** Records {@code result} for every pending tool call, keeping the history valid for providers. */
    public void closePendingToolCalls(String threadId, String result) {
        List<StoredMessage> history = require(threadId);
        synchronized (history) {
            String turnId = lastToolCallTurn(history);
            for (ToolCall call : pending(history)) {
                history.add(StoredMessage.toolResult(threadId, call, result, turnId, null));
            }
        }
    }

    /** Assistant of the last turn that requested tools (null: the global settings), as a run keeps its assistant. */
    public String toolCallAssistant(String threadId) {
        List<StoredMessage> history = require(threadId);
        synchronized (history) {
            for (int i = history.size() - 1; i >= 0; i--) {
                if (!history.get(i).toolCalls().isEmpty()) {
                    return history.get(i).assistantId();
                }
            }
            return null;
        }
    }

    /** Records the result of one pending tool call, in the turn that requested it. */
    public void appendToolResult(String threadId, ToolCall call, String result) {
        List<StoredMessage> history = require(threadId);
        synchronized (history) {
            history.add(StoredMessage.toolResult(threadId, call, result, lastToolCallTurn(history), null));
        }
    }

    /** Assistant tool-call turns since the last user message (tool rounds spent on the current input). */
    public int toolRoundsSinceLastUserMessage(String threadId) {
        List<StoredMessage> history = require(threadId);
        synchronized (history) {
            int rounds = 0;
            for (int i = history.size() - 1; i >= 0 && history.get(i).role() != StoredMessage.Role.USER; i--) {
                if (!history.get(i).toolCalls().isEmpty()) {
                    rounds++;
                }
            }
            return rounds;
        }
    }

    private static List<ToolCall> pending(List<StoredMessage> history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            StoredMessage message = history.get(i);
            if (message.role() == StoredMessage.Role.ASSISTANT && !message.toolCalls().isEmpty()) {
                Set<String> answered = new HashSet<>();
                for (StoredMessage later : history.subList(i + 1, history.size())) {
                    if (later.role() == StoredMessage.Role.TOOL) {
                        answered.add(later.toolCallId());
                    }
                }
                return message.toolCalls().stream().filter(c -> !answered.contains(c.id())).toList();
            }
        }
        return List.of();
    }

    private static String lastToolCallTurn(List<StoredMessage> history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            if (!history.get(i).toolCalls().isEmpty()) {
                return history.get(i).turnId();
            }
        }
        return null;
    }

    private List<StoredMessage> require(String threadId) {
        return conversation(threadId).messages;
    }

    private Conversation conversation(String threadId) {
        Conversation conversation = conversations.get(threadId);
        if (conversation == null) {
            throw notFound(threadId);
        }
        return conversation;
    }

    private static NotFoundException notFound(String threadId) {
        return new NotFoundException("No thread found with id '" + threadId + "'.");
    }
}
