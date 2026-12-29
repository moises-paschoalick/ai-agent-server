package ai.agent.channels;

import ai.agent.channels.whatsapp.WhatsAppClient;
import ai.agent.channels.whatsapp.WhatsAppException;
import ai.agent.errors.ApiException;
import ai.agent.errors.ConflictException;
import ai.agent.errors.ValidationException;
import ai.agent.security.SecretCipher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** What is particular to WhatsApp in the rules of {@link ChannelService}: credentials, number and verify token. */
@Component
class WhatsAppChannels {

    private static final int MAX_NUMBERS = 1000;
    private static final int VERIFY_TOKEN = 32;
    private static final String BASE62 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final Pattern PHONE_NUMBER_ID = Pattern.compile("\\d{1,30}");
    private static final Pattern NUMBER = Pattern.compile("[1-9]\\d{7,14}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ChannelStore store;
    private final WhatsAppClient whatsapp;
    private final SecretCipher cipher;

    WhatsAppChannels(ChannelStore store, WhatsAppClient whatsapp, SecretCipher cipher) {
        this.store = store;
        this.whatsapp = whatsapp;
        this.cipher = cipher;
    }

    /**
     * Applies the fields of the body; a missing or empty secret keeps the current one. A new token or number is
     * checked with Meta first.
     */
    Channel withFields(Channel channel, JsonNode json) {
        if (channel.requiredGroupId() != null) {
            throw new ValidationException("required_group_id is only for Telegram channels; use allowed_numbers", "required_group_id");
        }
        WhatsAppSettings current = channel.whatsapp();
        String phoneNumberId = ChannelService.text(json, "phone_number_id");
        String accessToken = ChannelService.text(json, "access_token");
        String appSecret = ChannelService.text(json, "app_secret");
        if (current == null) {
            require(phoneNumberId, "phone_number_id");
            require(accessToken, "access_token");
            require(appSecret, "app_secret");
            current = new WhatsAppSettings(null, null, null, null, newVerifyToken(), List.of(), null, null);
        }
        List<String> numbers = json.has("allowed_numbers") ? numbers(json.get("allowed_numbers")) : current.allowedNumbers();
        WhatsAppSettings settings = current.withAllowedNumbers(numbers);
        boolean newNumber = phoneNumberId != null && !phoneNumberId.equals(current.phoneNumberId());
        if (newNumber) {
            if (!PHONE_NUMBER_ID.matcher(phoneNumberId).matches()) {
                throw new ValidationException("phone_number_id must be the id of the number in Meta's panel (only digits), not the phone number",
                        "phone_number_id");
            }
            store.channels().stream().filter(c -> c.whatsapp() != null && phoneNumberId.equals(c.whatsapp().phoneNumberId())
                    && !c.id().equals(channel.id())).findFirst().ifPresent(c -> {
                        throw new ConflictException("This phone_number_id is already used by the channel '" + c.name() + "'.");
                    });
            settings = settings.withPhoneNumberId(phoneNumberId);
        }
        if (newNumber || accessToken != null) {
            settings = checked(settings, accessToken != null ? accessToken : token(channel));
        }
        if (appSecret != null) {
            settings = settings.withEncryptedAppSecret(cipher.encrypt(secretOwner(channel), appSecret));
        }
        return (accessToken == null ? channel : channel.withEncryptedToken(cipher.encrypt(channel.id(), accessToken))).withWhatsapp(settings);
    }

    /** Asks Meta again whether the token still sees the number. */
    Channel checked(Channel channel) {
        return channel.withWhatsapp(checked(channel.whatsapp(), token(channel)));
    }

    private WhatsAppSettings checked(WhatsAppSettings settings, String token) {
        try {
            WhatsAppClient.Number number = whatsapp.number(token, settings.phoneNumberId());
            return settings.withDisplayPhone(number.displayPhone()).withVerifiedName(number.verifiedName());
        } catch (WhatsAppException e) {
            if (e.invalidToken()) {
                throw new ValidationException("access_token was refused by Meta: " + e.getMessage(), "access_token");
            }
            if (e.unknownObject()) {
                throw new ValidationException("phone_number_id was not found with this access_token: " + e.getMessage(), "phone_number_id");
            }
            throw new ApiException(HttpStatus.BAD_GATEWAY, "server_error", "server_error", "WhatsApp: " + e.getMessage());
        }
    }

    private String token(Channel channel) {
        try {
            return cipher.decrypt(channel.id(), channel.encryptedToken());
        } catch (SecretCipher.UnreadableSecretException e) {
            throw new ConflictException(e.getMessage());
        }
    }

    /** @throws SecretCipher.UnreadableSecretException when the secrets key was lost */
    String appSecret(Channel channel) {
        return cipher.decrypt(secretOwner(channel), channel.whatsapp().encryptedAppSecret());
    }

    /** Another owner than the token's, so one encrypted value cannot take the place of the other. */
    static String secretOwner(Channel channel) {
        return channel.id() + ":app_secret";
    }

    static String newVerifyToken() {
        StringBuilder token = new StringBuilder();
        for (int i = 0; i < VERIFY_TOKEN; i++) {
            token.append(BASE62.charAt(RANDOM.nextInt(BASE62.length())));
        }
        return token.toString();
    }

    private static void require(String value, String field) {
        if (value == null) {
            throw new ValidationException(field + " is required", field);
        }
    }

    private static List<String> numbers(JsonNode json) {
        if (json.isNull()) {
            return List.of();
        }
        if (!json.isArray() || json.size() > MAX_NUMBERS) {
            throw new ValidationException("allowed_numbers must be a list of at most " + MAX_NUMBERS + " numbers", "allowed_numbers");
        }
        List<String> numbers = new ArrayList<>();
        for (JsonNode each : json) {
            String number = each.isString() ? each.asString().strip() : "";
            if (!NUMBER.matcher(number).matches()) {
                throw new ValidationException("allowed_numbers must have international numbers with only digits, such as 5511987654321 (got '"
                        + (each.isString() ? number : each.toString()) + "')", "allowed_numbers");
            }
            if (!numbers.contains(number)) {
                numbers.add(number);
            }
        }
        return numbers;
    }
}
