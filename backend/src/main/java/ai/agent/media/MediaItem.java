package ai.agent.media;

/** A stored media file without its bytes; {@code createdAt} in epoch seconds. */
public record MediaItem(String id, String threadId, MediaKind kind, String mimeType, int size, long createdAt) {
}
