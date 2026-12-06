package ai.agent.controller;


import ai.agent.memory.ConversationStore;
import ai.agent.media.MediaResolver;
import ai.agent.memory.StoredMessage;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/threads")
@RequiredArgsConstructor
public class ThreadController {

    private final ConversationStore conversations;

    /**
     * Visible message of the sync history; {@code images} (empty without images) are "/media/{id}" paths,
     * or data URLs for images stored inline before the media store.
     */
    public record HistoryItem(String role, String content, List<String> images, List<FileView> files) {}

    /** An audio or PDF of the message: {@code url} is the "/media/{id}" of the original, {@code text} what was read from it. */
    public record FileView(String name, String type, String url, String text) {}

    /** A thread belongs to no assistant: each /chat message says which one answers (as /v1 runs do). */
    @PostMapping
    public Map<String, String> createThread() {
        return Map.of("conversation_id", conversations.create());
    }

    @GetMapping
    public List<String> listThreads() {
        return conversations.ids();
    }

    /** Item of GET /threads/summaries (the list of GET /threads stays as plain ids). */
    public record ThreadSummaryView(@JsonProperty("conversation_id") String conversationId,
                                    @JsonProperty("created_at") long createdAt,
                                    @JsonProperty("assistant_id") String assistantId,
                                    String title,
                                    @JsonProperty("message_count") int messageCount,
                                    @JsonProperty("last_activity_at") long lastActivityAt) {}

    @GetMapping("/summaries")
    public List<ThreadSummaryView> summaries() {
        return conversations.summaries().stream()
                .map(s -> new ThreadSummaryView(s.id(), s.createdAt(), s.assistantId(), s.title(), s.messageCount(), s.lastActivityAt()))
                .toList();
    }

    @GetMapping("/{conversationId}/history")
    public List<HistoryItem> history(@PathVariable String conversationId) {
        return conversations.messages(conversationId).stream()
                .filter(StoredMessage::visible)
                .map(m -> new HistoryItem(m.role().name().toLowerCase(), m.content(),
                        m.images().stream().map(MediaResolver::historyUrl).toList(),
                        m.files().stream().map(f -> new FileView(f.name(), f.kind().value(), MediaResolver.url(f.mediaId()), f.text())).toList()))
                .toList();
    }

    @DeleteMapping("/{conversationId}")
    public Map<String, String> delete(@PathVariable String conversationId) {
        conversations.delete(conversationId);
        return Map.of("message", "Thread deleted");
    }
}
