package ai.agent.channels.telegram;

import ai.agent.channels.ChannelMessage.Media;

/**
 * An update of the bot. {@code message} is null when it is not a text, audio, image or PDF sent in a private
 * chat, the only kinds a channel answers.
 */
public record TelegramUpdate(long id, Message message) {

    /** {@code text} is the caption (possibly empty) when there is {@code media}; a text message has none. */
    public record Message(String userId, String userName, String text, Media media) {}
}
