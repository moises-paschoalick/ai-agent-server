package ai.agent.channels.telegram;

import ai.agent.media.MediaKind;

/**
 * An update of the bot. {@code message} is null when it is not a text, audio, image or PDF sent in a private
 * chat, the only kinds a channel answers.
 */
public record TelegramUpdate(long id, Message message) {

    /** {@code text} is the caption (possibly empty) when there is {@code media}; a text message has none. */
    public record Message(String userId, String userName, String text, Media media) {}

    /** A file to be downloaded by {@code fileId}. {@code size} (bytes) and {@code duration} (seconds, audio) are null when not told,
     * {@code name} when it is not a document. */
    public record Media(MediaKind kind, String fileId, String mimeType, Long size, Integer duration, String name) {}
}
