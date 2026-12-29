package ai.agent.channels;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.With;

/**
 * A Telegram bot, a WhatsApp number or a web chat answered by an assistant. {@code encryptedToken} (of the bot, or Meta's
 * access token) never leaves the server; {@code whatsapp} is set only in WhatsApp channels, which have no bot (id 0) nor
 * group; a web channel has no bot, token, group, typing or media, and has {@code web} ({@link WebSettings#EMPTY} in the others).
 * {@code requiredGroupId} null means anyone is answered. {@code typing}: the contact sees the bot typing
 * while the run goes on. {@code sendFailureText}: the contact gets {@code failureText} when there is no answer.
 * In channels saved before they existed, {@code type} (Telegram), {@code typing} (true), {@code media} (nothing on) and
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
        WhatsAppSettings whatsapp,
        WebSettings web) {

    public Channel {
        type = type == null ? ChannelType.TELEGRAM : type;
        typing = typing == null || typing;
        sendFailureText = sendFailureText == null || sendFailureText;
        media = media == null ? MediaSettings.NONE : media;
        web = web == null ? WebSettings.EMPTY : web;
    }

    @JsonIgnore
    public boolean isWebChannel() {
        return type == ChannelType.WEB;
    }
}
