package ai.agent.channels;

import lombok.With;

import java.util.List;

/**
 * The number of a WhatsApp channel. Its access token is the {@code encryptedToken} of the channel.
 * {@code encryptedAppSecret} signs the notifications and never leaves the server; {@code verifyToken} only proves to
 * Meta that the webhook is ours, and is shown. {@code allowedNumbers} empty means anyone is answered.
 * {@code verifiedAt} and {@code lastEventAt} (epoch seconds) are null until Meta calls.
 */
@With
public record WhatsAppSettings(
        String phoneNumberId,
        String displayPhone,
        String verifiedName,
        String encryptedAppSecret,
        String verifyToken,
        List<String> allowedNumbers,
        Long verifiedAt,
        Long lastEventAt) {

    public WhatsAppSettings {
        allowedNumbers = allowedNumbers == null ? List.of() : List.copyOf(allowedNumbers);
    }
}
