package ai.agent.channels;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.With;

/**
 * A Telegram bot or a web chat answered by an assistant. A web channel has no bot ({@code botId} 0, no token, no group,
 * no typing, no media) and has {@code web}; a Telegram one has {@link WebSettings#EMPTY}. Channels saved before
 * {@code type} existed are Telegram.
 * <p>Telegram: {@code encryptedToken} never leaves the server;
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
        Boolean sendFailureText,
        ChannelType type,
        WebSettings web) {

    public Channel {
        typing = typing == null || typing;
        sendFailureText = sendFailureText == null || sendFailureText;
        media = media == null ? MediaSettings.NONE : media;
        type = type == null ? ChannelType.TELEGRAM : type;
        web = web == null ? WebSettings.EMPTY : web;
    }

    @JsonIgnore
    public boolean isWebChannel() {
        return type == ChannelType.WEB;
    }
}
