package ai.agent.tools.internal;

import java.util.List;

/**
 * What an internal tool returns: {@code text} for the model (never the bytes) and the files it
 * produced, in order.
 */
public record InternalToolResult(String text, List<GeneratedMedia> media) {

    public InternalToolResult {
        media = media == null ? List.of() : List.copyOf(media);
    }

    public static InternalToolResult success(String text, List<GeneratedMedia> media) {
        return new InternalToolResult(text, media);
    }

    /** A failure the model reads, in the same "Error: ..." form as the system tools. */
    public static InternalToolResult failure(String reason) {
        return new InternalToolResult("Error: " + reason, List.of());
    }
}
