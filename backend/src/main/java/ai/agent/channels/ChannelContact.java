package ai.agent.channels;

/** A person talking to a channel. {@code id} is the Telegram user id; {@code threadId} null when the next accepted message starts a new thread. */
public record ChannelContact(String channelId, String id, String name, String threadId) {
}
