package com.agentcore.controller;


import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.StoredMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/threads")
@RequiredArgsConstructor
public class ThreadController {

    private final ConversationStore conversations;

    /** Visible message of the sync history. */
    public record HistoryItem(String role, String content) {}

    @PostMapping
    public Map<String, String> createThread() {
        return Map.of("conversation_id", conversations.create());
    }

    @GetMapping
    public List<String> listThreads() {
        return conversations.ids();
    }

    @GetMapping("/{conversationId}/history")
    public List<HistoryItem> history(@PathVariable String conversationId) {
        return conversations.messages(conversationId).stream()
                .filter(StoredMessage::visible)
                .map(m -> new HistoryItem(m.role().name().toLowerCase(), m.content()))
                .toList();
    }

    @DeleteMapping("/{conversationId}")
    public Map<String, String> delete(@PathVariable String conversationId) {
        conversations.delete(conversationId);
        return Map.of("message", "Thread deleted");
    }
}
