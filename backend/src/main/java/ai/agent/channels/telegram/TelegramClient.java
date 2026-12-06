package ai.agent.channels.telegram;

import ai.agent.media.MediaKind;
import ai.agent.memory.ImageInputs;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/**
 * The few Bot API methods a channel needs. The token goes in the URL, so failures become
 * {@link TelegramException} with only Telegram's code and description.
 */
@Component
public class TelegramClient {

    /** Longest text of one message, in UTF-16 units. */
    public static final int MAX_TEXT = 4096;

    /** Actions of {@link #sendAction}: what the contact sees the bot doing, for some seconds. */
    public static final String TYPING = "typing";
    public static final String RECORDING = "record_voice";

    /** For the whole transfer of a file. */
    private static final Duration FILE_TIMEOUT = Duration.ofMinutes(1);
    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/webp");
    private static final Pattern TOKEN = Pattern.compile("\\d+:[A-Za-z0-9_-]+");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Bot(long id, String username) {}

    /** Formatting of a piece of text; positions in UTF-16 units, as in a Java string. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Entity(String type, int offset, int length, String url, String language) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String apiUrl;
    private final Duration timeout;

    @Autowired
    public TelegramClient(@Value("${agent.telegram.api-url:https://api.telegram.org}") String apiUrl) {
        this(apiUrl, Duration.ofSeconds(15));
    }

    TelegramClient(String apiUrl, Duration timeout) {
        this.apiUrl = apiUrl.replaceAll("/+$", "");
        this.timeout = timeout;
    }

    public static boolean wellFormed(String token) {
        return token != null && TOKEN.matcher(token).matches();
    }

    public Bot getMe(String token) {
        JsonNode me = call(token, "getMe", Map.of(), timeout);
        return new Bot(me.path("id").asLong(), me.path("username").asString(""));
    }

    /** Whether another integration receives the bot's updates through a webhook. */
    public boolean hasWebhook(String token) {
        return !call(token, "getWebhookInfo", Map.of(), timeout).path("url").asString("").isEmpty();
    }

    /** Pending updates are kept and delivered by {@link #getUpdates}. */
    public void deleteWebhook(String token) {
        call(token, "deleteWebhook", Map.of("drop_pending_updates", false), timeout);
    }

    /**
     * Updates not confirmed yet, waiting up to {@code wait} for one. {@code offset} confirms every update
     * before it; null confirms nothing.
     */
    public List<TelegramUpdate> getUpdates(String token, Long offset, Duration wait) {
        Map<String, Object> body = offset == null
                ? Map.of("timeout", wait.toSeconds(), "allowed_updates", List.of("message"))
                : Map.of("timeout", wait.toSeconds(), "allowed_updates", List.of("message"), "offset", offset);
        List<TelegramUpdate> updates = new ArrayList<>();
        for (JsonNode update : call(token, "getUpdates", body, timeout.plus(wait))) {
            updates.add(new TelegramUpdate(update.path("update_id").asLong(), message(update.path("message"))));
        }
        return updates;
    }

    /** Whether the person is in the group (a restricted person may or may not be). */
    public boolean isMember(String token, String groupId, String userId) {
        JsonNode member;
        try {
            member = call(token, "getChatMember", Map.of("chat_id", groupId, "user_id", Long.parseLong(userId)), timeout);
        } catch (TelegramException e) {
            String description = e.getMessage().toLowerCase();
            if (e.code() == 400 && (description.contains("user not found") || description.contains("member not found")
                    || description.contains("participant_id_invalid"))) {
                return false;
            }
            throw e;
        }
        return switch (member.path("status").asString("")) {
            case "creator", "administrator", "member" -> true;
            case "restricted" -> member.path("is_member").asBoolean(false);
            default -> false;
        };
    }

    public void sendAction(String token, String chatId, String action) {
        call(token, "sendChatAction", Map.of("chat_id", chatId, "action", action), timeout);
    }

    public void sendMessage(String token, String chatId, String text) {
        sendMessage(token, chatId, text, List.of());
    }

    /** The formatting goes apart from the text (no parse_mode), so nothing in the text can be invalid markup. */
    public void sendMessage(String token, String chatId, String text, List<Entity> entities) {
        Map<String, Object> body = new HashMap<>(Map.of("chat_id", chatId, "text", text));
        if (!entities.isEmpty()) {
            body.put("entities", entities);
        }
        call(token, "sendMessage", body, timeout);
    }

    /** An MP3 shown as a voice message. */
    public void sendVoice(String token, String chatId, byte[] mp3) {
        upload(token, "sendVoice", chatId, "voice", mp3);
    }

    /** An MP3 shown as an audio file. */
    public void sendAudio(String token, String chatId, byte[] mp3) {
        upload(token, "sendAudio", chatId, "audio", mp3);
    }

    /** The content of a file received by the bot, or null when it has more than {@code maxBytes}. */
    public byte[] download(String token, String fileId, int maxBytes) {
        String path = call(token, "getFile", Map.of("file_id", fileId), timeout).path("file_path").asString("");
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        CompletableFuture<HttpResponse<Void>> transfer = null;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl + "/file/bot" + token + "/" + path)).timeout(FILE_TIMEOUT).build();
            // The timeout of the request ends with the headers; the one of get() covers the content too
            transfer = http.sendAsync(request, HttpResponse.BodyHandlers.ofByteArrayConsumer(piece -> piece.ifPresent(bytes -> {
                if (content.size() <= maxBytes) {
                    content.writeBytes(bytes);
                }
            })));
            int status = transfer.get(FILE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS).statusCode();
            if (status != 200) {
                throw new TelegramException(status, "Telegram did not deliver the file (HTTP " + status + ").", null);
            }
        } catch (InterruptedException e) {
            transfer.cancel(true);
            Thread.currentThread().interrupt();
            throw new TelegramException(0, "The call to Telegram was interrupted.", null);
        } catch (TimeoutException e) {
            transfer.cancel(true);
            throw new TelegramException(0, "Telegram took too long to deliver the file.", null);
        } catch (ExecutionException | IllegalArgumentException e) {
            throw new TelegramException(0, "Telegram did not deliver the file.", null);
        }
        return content.size() > maxBytes ? null : content.toByteArray();
    }

    private static TelegramUpdate.Message message(JsonNode message) {
        JsonNode from = message.path("from");
        if (!message.path("chat").path("type").asString("").equals("private") || !from.has("id")) {
            return null;
        }
        String text = message.path("text").asString("");
        TelegramUpdate.Media media = text.isBlank() ? media(message) : null;
        if (text.isBlank() && media == null) {
            return null;
        }
        String name = (from.path("first_name").asString("") + " " + from.path("last_name").asString("")).strip();
        return new TelegramUpdate.Message(String.valueOf(from.path("id").asLong()), name,
                media == null ? text : message.path("caption").asString("").strip(), media);
    }

    private static TelegramUpdate.Media media(JsonNode message) {
        if (message.has("voice")) {
            return media(MediaKind.AUDIO, message.path("voice"), "audio/ogg");
        }
        if (message.has("audio")) {
            return media(MediaKind.AUDIO, message.path("audio"), "audio/mpeg");
        }
        if (IMAGE_TYPES.contains(message.path("document").path("mime_type").asString(""))) {
            return media(MediaKind.IMAGE, message.path("document"), null);
        }
        if (message.path("document").path("mime_type").asString("").equals("application/pdf")) {
            return media(MediaKind.DOCUMENT, message.path("document"), null);
        }
        // The same photo in several sizes, from the smallest: the largest one that may be read
        TelegramUpdate.Media photo = null;
        for (JsonNode size : message.path("photo")) {
            if (photo == null || size.path("file_size").asLong(0) <= ImageInputs.MAX_BYTES) {
                photo = media(MediaKind.IMAGE, size, "image/jpeg");
            }
        }
        return photo;
    }

    private static TelegramUpdate.Media media(MediaKind kind, JsonNode file, String defaultType) {
        return new TelegramUpdate.Media(kind, file.path("file_id").asString(""), file.path("mime_type").asString(defaultType),
                file.has("file_size") ? file.path("file_size").asLong() : null, file.has("duration") ? file.path("duration").asInt() : null,
                file.has("file_name") ? file.path("file_name").asString("") : null);
    }

    private void upload(String token, String method, String chatId, String field, byte[] mp3) {
        String boundary = UUID.randomUUID().toString();
        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"chat_id\"\r\n\r\n" + chatId
                + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + field + "\"; filename=\"answer.mp3\"\r\n"
                + "Content-Type: audio/mpeg\r\n\r\n";
        String tail = "\r\n--" + boundary + "--\r\n";
        post(token, method, "multipart/form-data; boundary=" + boundary, HttpRequest.BodyPublishers.ofByteArrays(List.of(
                head.getBytes(StandardCharsets.UTF_8), mp3, tail.getBytes(StandardCharsets.UTF_8))), FILE_TIMEOUT);
    }

    private JsonNode call(String token, String method, Map<String, Object> body, Duration limit) {
        return post(token, method, "application/json", HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)), limit);
    }

    private JsonNode post(String token, String method, String contentType, HttpRequest.BodyPublisher body, Duration limit) {
        if (!wellFormed(token)) {
            throw new TelegramException(401, "The bot token is malformed.", null);
        }
        JsonNode answer;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl + "/bot" + token + "/" + method))
                    .timeout(limit)
                    .header("Content-Type", contentType)
                    .POST(body)
                    .build();
            answer = JSON.readTree(http.send(request, HttpResponse.BodyHandlers.ofString()).body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TelegramException(0, "The call to Telegram was interrupted.", null);
        } catch (IOException | RuntimeException e) {
            throw new TelegramException(0, "Telegram did not answer (" + e.getClass().getSimpleName() + ").", null);
        }
        if (answer != null && answer.path("ok").asBoolean(false)) {
            return answer.path("result");
        }
        int code = answer == null ? 0 : answer.path("error_code").asInt(0);
        String description = answer == null ? "" : answer.path("description").asString("");
        JsonNode retryAfter = answer == null ? null : answer.path("parameters").get("retry_after");
        throw new TelegramException(code, (description.isBlank() ? "Telegram sent an invalid answer." : description).replace(token, "***"),
                retryAfter == null ? null : retryAfter.asInt());
    }
}
