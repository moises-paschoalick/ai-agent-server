package ai.agent.media;

/** A stored media file with its bytes. */
public record MediaContent(MediaItem item, byte[] bytes) {
}
