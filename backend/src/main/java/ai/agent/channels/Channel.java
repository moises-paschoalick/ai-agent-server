package ai.agent.channels;

import lombok.With;

/**
 * A Telegram bot answered by an assistant. {@code encryptedToken} never leaves the server;
 * {@code requiredGroupId} null means anyone is answered. {@code typing}: the contact sees the bot typing
 * while the run goes on. In channels saved before they existed, {@code typing} (true) and {@code media}
 * (nothing on) are null.
 */
@With
public record Channel(
        String id,
        long createdAt,
        String name,
        long botId,
        String botUsername,
        String encryptedToken,
        String assistantId,
        String requiredGroupId,
        String refusalText,
        String failureText,
        boolean active,
        Boolean typing,
        MediaSettings media) {

    public Channel {
        typing = typing == null || typing;
        media = media == null ? MediaSettings.NONE : media;
    }
}
