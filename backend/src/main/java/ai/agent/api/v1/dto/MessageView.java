package ai.agent.api.v1.dto;

import ai.agent.media.MediaResolver;
import ai.agent.memory.StoredMessage;
import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * OpenAI "thread.message" object: a text part (when there is text) followed by one image_url part per
 * image, with its data URL (read from the media store, or inline for older messages); an answer
 * that was stopped or cut is incomplete.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record MessageView(
        String id,
        String object,
        long createdAt,
        String threadId,
        String status,
        IncompleteDetails incompleteDetails,
        Long completedAt,
        Long incompleteAt,
        String role,
        List<ContentPart> content,
        String assistantId,
        String runId,
        List<Object> attachments,
        Map<String, String> metadata) {

    /** Either {"type":"text","text":{...}} or {"type":"image_url","image_url":{...}}. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ContentPart(String type, Text text, ImageUrl imageUrl) {

        static ContentPart text(String value) {
            return new ContentPart("text", new Text(value, List.of()), null);
        }

        static ContentPart image(String url) {
            return new ContentPart("image_url", null, new ImageUrl(url, "auto"));
        }
    }

    /** run_cancelled or max_tokens: the name OpenAI gives in a message to what a run calls max_completion_tokens. */
    public record IncompleteDetails(String reason) {

        static IncompleteDetails of(String stored) {
            return new IncompleteDetails(StoredMessage.MAX_TOKENS.equals(stored) ? "max_tokens" : stored);
        }
    }

    public record ImageUrl(String url, String detail) {}

    public record Text(String value, List<Object> annotations) {}

    public static MessageView of(StoredMessage m, MediaResolver media) {
        boolean complete = m.incompleteReason() == null;
        return new MessageView(m.id(), "thread.message", m.createdAt(), m.threadId(), complete ? "completed" : "incomplete",
                complete ? null : IncompleteDetails.of(m.incompleteReason()), complete ? m.createdAt() : null,
                complete ? null : m.createdAt(),
                m.role().name().toLowerCase(),
                content(m, media),
                m.assistantId(), m.runId(), List.of(), m.metadata());
    }

    private static List<ContentPart> content(StoredMessage m, MediaResolver media) {
        List<ContentPart> parts = new ArrayList<>();
        String text = m.fullText();
        if ((text != null && !text.isEmpty()) || m.images().isEmpty()) {
            parts.add(ContentPart.text(text));
        }
        m.images().forEach(image -> media.dataUrl(image).ifPresent(url -> parts.add(ContentPart.image(url))));
        return List.copyOf(parts);
    }
}
