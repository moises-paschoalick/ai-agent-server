package com.agentcore.memory;

import com.agentcore.common.Ids;
import com.agentcore.errors.NotFoundException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Conversations kept in memory. Each conversation serializes its own reads and writes,
 * so its history is never left half-written.
 */
@Component
public class ConversationStore {

    private final Map<String, List<StoredMessage>> conversations = new ConcurrentHashMap<>();

    public String create() {
        String id = Ids.newId("thread_");
        conversations.put(id, new ArrayList<>());
        return id;
    }

    public boolean exists(String threadId) {
        return conversations.containsKey(threadId);
    }

    public List<String> ids() {
        return new ArrayList<>(conversations.keySet());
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
        List<StoredMessage> history = conversations.get(threadId);
        if (history == null) {
            throw notFound(threadId);
        }
        return history;
    }

    private static NotFoundException notFound(String threadId) {
        return new NotFoundException("No thread found with id '" + threadId + "'.");
    }
}
