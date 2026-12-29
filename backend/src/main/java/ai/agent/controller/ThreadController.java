package ai.agent.controller;


import ai.agent.audit.ApiCallScope;
import ai.agent.channels.ChannelContact;
import ai.agent.channels.ChannelStore;
import ai.agent.memory.ConversationStore;
import ai.agent.media.MediaResolver;
import ai.agent.memory.StoredMessage;
import ai.agent.runs.PlaygroundRuns;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/threads")
@RequiredArgsConstructor
public class ThreadController {

    private final ConversationStore conversations;
    private final ChannelStore channels;
    private final PlaygroundRuns playgroundRuns;

    /**
     * Visible message of the sync history; {@code images} (empty without images) are "/media/{id}" paths,
     * or data URLs for images stored inline before the media store. {@code incompleteReason}: run_cancelled,
     * max_completion_tokens or null, as in the /chat answer.
     */
    public record HistoryItem(String role, String content, List<String> images, List<FileView> files,
                              @JsonProperty("incomplete_reason") String incompleteReason) {}

    /** An audio or PDF of the message: {@code url} is the "/media/{id}" of the original, {@code text} what was read from it. */
    public record FileView(String name, String type, String url, String text) {}

    /** A thread belongs to no assistant: each /chat message says which one answers (as /v1 runs do). */
    @PostMapping
    public Map<String, String> createThread() {
        String id = conversations.create();
        ApiCallScope.thread(id);
        return Map.of("conversation_id", id);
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
                                    @JsonProperty("last_activity_at") long lastActivityAt,
                                    ContactView contact) {}

    /** The channel contact talking in the thread now. */
    public record ContactView(@JsonProperty("channel_id") String channelId, String id, String name) {}

    @GetMapping("/summaries")
    public List<ThreadSummaryView> summaries() {
        Map<String, ContactView> contacts = channels.contactsWithThread().stream().collect(Collectors.toMap(
                ChannelContact::threadId, c -> new ContactView(c.channelId(), c.id(), c.name()), (first, other) -> first));
        return conversations.summaries().stream()
                .map(s -> new ThreadSummaryView(s.id(), s.createdAt(), s.assistantId(), s.title(), s.messageCount(), s.lastActivityAt(),
                        contacts.get(s.id())))
                .toList();
    }

    @GetMapping("/{conversationId}/history")
    public List<HistoryItem> history(@PathVariable String conversationId) {
        return conversations.messages(conversationId).stream()
                .filter(StoredMessage::visible)
                .map(m -> new HistoryItem(m.role().name().toLowerCase(), m.content(),
                        m.images().stream().map(MediaResolver::historyUrl).toList(),
                        m.files().stream().map(f -> new FileView(f.name(), f.kind().value(), MediaResolver.url(f.mediaId()), f.text())).toList(),
                        m.incompleteReason()))
                .toList();
    }

    /** {@code runId}: the playground run that was stopped; null, with {@code stopped} false, when none was running. */
    public record StopView(@JsonProperty("run_id") String runId, boolean stopped) {}

    /** Stops the answer being given to a /chat of the thread. Does not wait for it: the /chat itself answers with what there was. */
    @PostMapping("/{conversationId}/stop")
    public StopView stop(@PathVariable String conversationId) {
        conversations.thread(conversationId);
        return playgroundRuns.stop(conversationId)
                .map(run -> new StopView(run.id(), true))
                .orElse(new StopView(null, false));
    }

    @DeleteMapping("/{conversationId}")
    public Map<String, String> delete(@PathVariable String conversationId) {
        conversations.delete(conversationId);
        return Map.of("message", "Thread deleted");
    }
}
