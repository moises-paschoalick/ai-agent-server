package ai.agent.channels;

import lombok.With;

/**
 * A Telegram bot answered by an assistant. {@code encryptedToken} never leaves the server;
 * {@code requiredGroupId} null means anyone is answered. {@code typing}: the contact sees the bot typing
 * while the run goes on. {@code sendFailureText}: the contact gets {@code failureText} when there is no answer.
 * In channels saved before they existed, {@code typing} (true), {@code media} (nothing on) and
 * {@code sendFailureText} (true) are null.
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
        MediaSettings media,
        Boolean sendFailureText) {

    public Channel {
        typing = typing == null || typing;
        sendFailureText = sendFailureText == null || sendFailureText;
        media = media == null ? MediaSettings.NONE : media;
    }
}
