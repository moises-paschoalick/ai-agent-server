package ai.agent.channels.whatsapp;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** The few calls of the WhatsApp Cloud API (Meta's Graph API) a channel needs. Failures are {@link WhatsAppException}. */
@Component
public class WhatsAppClient {

    /** For the whole transfer of a file. */
    private static final Duration FILE_TIMEOUT = Duration.ofMinutes(1);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** The number as people see it, and the name Meta approved for it ("" when not told). */
    public record Number(String displayPhone, String verifiedName) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String apiUrl;
    private final String version;
    private final Duration timeout;

    @Autowired
    public WhatsAppClient(@Value("${agent.whatsapp.api-url:https://graph.facebook.com}") String apiUrl,
                          @Value("${agent.whatsapp.graph-version:v27.0}") String version) {
        this(apiUrl, version, Duration.ofSeconds(20));
    }

    WhatsAppClient(String apiUrl, String version, Duration timeout) {
        this.apiUrl = apiUrl.strip().replaceAll("/+$", "");
        this.version = version.strip();
        this.timeout = timeout;
    }

    /** Fails when the token is refused or cannot see the number. */
    public Number number(String token, String phoneNumberId) {
        JsonNode number = call(token, get(path(phoneNumberId) + "?fields=display_phone_number,verified_name"), timeout);
        return new Number(number.path("display_phone_number").asString(""), number.path("verified_name").asString(""));
    }

    /** {@code replyTo}: id of the message shown as answered, or null. {@code tag}: comes back in {@link WhatsAppNotification.Undelivered}. */
    public void sendText(String token, String phoneNumberId, String contactId, String text, String replyTo, String tag) {
        Map<String, Object> body = message(contactId, "text", Map.of("body", text, "preview_url", false), tag);
        if (replyTo != null) {
            body.put("context", Map.of("message_id", replyTo));
        }
        call(token, post(path(phoneNumberId) + "/messages", body), timeout);
    }

    /** {@code typing}: also shows "typing", until an answer is sent or for about 25 seconds. */
    public void markRead(String token, String phoneNumberId, String messageId, boolean typing) {
        Map<String, Object> body = new HashMap<>(Map.of("messaging_product", "whatsapp", "status", "read", "message_id", messageId));
        if (typing) {
            body.put("typing_indicator", Map.of("type", "text"));
        }
        call(token, post(path(phoneNumberId) + "/messages", body), timeout);
    }

    /** Uploads an MP3 and returns its media id, for {@link #sendAudio}. */
    public String uploadAudio(String token, String phoneNumberId, byte[] mp3) {
        String boundary = UUID.randomUUID().toString();
        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"messaging_product\"\r\n\r\nwhatsapp"
                + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"type\"\r\n\r\naudio/mpeg"
                + "\r\n--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"answer.mp3\"\r\n"
                + "Content-Type: audio/mpeg\r\n\r\n";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(head.getBytes(StandardCharsets.UTF_8));
        body.writeBytes(mp3);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest.Builder request = request(path(phoneNumberId) + "/media")
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                // One array, so the request has a Content-Length; a list of them would go in chunks
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        String id = call(token, request, FILE_TIMEOUT).path("id").asString("");
        if (id.isEmpty()) {
            throw new WhatsAppException(0, 0, null, "Meta sent an invalid answer.");
        }
        return id;
    }

    public void sendAudio(String token, String phoneNumberId, String contactId, String mediaId, String tag) {
        call(token, post(path(phoneNumberId) + "/messages", message(contactId, "audio", Map.of("id", mediaId), tag)), timeout);
    }

    /** The content of a file sent by a contact, or null when it has more than {@code maxBytes}. */
    public byte[] download(String token, String phoneNumberId, String mediaId, int maxBytes) {
        JsonNode media = call(token, get(path(mediaId) + "?phone_number_id=" + encode(phoneNumberId)), timeout);
        if (media.path("file_size").asLong(0) > maxBytes) {
            return null;
        }
        URI url = mediaUrl(media.path("url").asString(""));
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        CompletableFuture<HttpResponse<Void>> transfer = null;
        try {
            HttpRequest request = HttpRequest.newBuilder(url).timeout(FILE_TIMEOUT)
                    .header("Authorization", "Bearer " + token).build();
            // The timeout of the request ends with the headers; the one of get() covers the content too
            transfer = http.sendAsync(request, HttpResponse.BodyHandlers.ofByteArrayConsumer(piece -> piece.ifPresent(bytes -> {
                if (content.size() <= maxBytes) {
                    content.writeBytes(bytes);
                }
            })));
            int status = transfer.get(FILE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS).statusCode();
            if (status != 200) {
                throw new WhatsAppException(status, status, null, "Meta did not deliver the file (HTTP " + status + ").");
            }
        } catch (InterruptedException e) {
            if (transfer != null) {
                transfer.cancel(true);
            }
            throw interrupted();
        } catch (TimeoutException e) {
            transfer.cancel(true);
            throw new WhatsAppException(0, 0, null, "Meta took too long to deliver the file.");
        } catch (ExecutionException | IllegalArgumentException e) {
            throw new WhatsAppException(0, 0, null, "Meta did not deliver the file.");
        }
        return content.size() > maxBytes ? null : content.toByteArray();
    }

    /** The access token goes with this call: never without encryption, unless the API itself is local (simulator and tests). */
    private URI mediaUrl(String url) {
        try {
            URI uri = URI.create(url);
            if ("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme()) && apiUrl.startsWith("http://"))) {
                return uri;
            }
        } catch (IllegalArgumentException e) {
            // falls through to the same message
        }
        throw new WhatsAppException(0, 0, null, "Meta sent an invalid address for the file.");
    }

    /** People who hide their number have a business-scoped id ("BR.123..."), which goes in another field. */
    private static Map<String, Object> message(String contactId, String type, Map<String, Object> content, String tag) {
        boolean number = contactId.chars().allMatch(c -> c >= '0' && c <= '9');
        return new HashMap<>(Map.of("messaging_product", "whatsapp", "recipient_type", "individual",
                number ? "to" : "recipient", contactId, "type", type, type, content, "biz_opaque_callback_data", tag));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String path(String id) {
        return apiUrl + "/" + version + "/" + encode(id);
    }

    private static HttpRequest.Builder request(String url) {
        try {
            return HttpRequest.newBuilder(URI.create(url));
        } catch (IllegalArgumentException e) {
            throw new WhatsAppException(0, 0, null, "The address of the Graph API is invalid (AGENT_WHATSAPP_API_URL).");
        }
    }

    private static HttpRequest.Builder get(String url) {
        return request(url).GET();
    }

    private static HttpRequest.Builder post(String url, Map<String, Object> body) {
        return request(url).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
    }

    private static WhatsAppException interrupted() {
        Thread.currentThread().interrupt();
        return new WhatsAppException(0, 0, null, "The call to Meta was interrupted.");
    }

    private JsonNode call(String token, HttpRequest.Builder request, Duration limit) {
        try {
            request.header("Authorization", "Bearer " + token);
        } catch (IllegalArgumentException e) {
            throw new WhatsAppException(190, 401, null, "The access token is malformed.");
        }
        HttpResponse<String> response;
        try {
            response = http.send(request.timeout(limit).build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            throw interrupted();
        } catch (IOException | RuntimeException e) {
            throw new WhatsAppException(0, 0, null, "Meta did not answer (" + e.getClass().getSimpleName() + ").");
        }
        JsonNode answer;
        try {
            answer = JSON.readTree(response.body());
        } catch (RuntimeException e) {
            answer = JSON.createObjectNode();
        }
        int status = response.statusCode();
        JsonNode error = answer.path("error");
        if (status / 100 == 2 && error.isMissingNode()) {
            return answer;
        }
        int code = error.path("code").asInt(status);
        throw new WhatsAppException(code, status, retryAfter(response), describe(error, "Meta refused the call (HTTP " + status + ").").replace(token, "***"));
    }

    private static Integer retryAfter(HttpResponse<?> response) {
        Optional<String> seconds = response.headers().firstValue("Retry-After").filter(s -> s.matches("\\d{1,4}"));
        return seconds.map(Integer::valueOf).orElse(null);
    }

    /** An error of the Graph API or of a status notification; {@code unknown} when it says nothing. */
    static String describe(JsonNode error, String unknown) {
        int code = error.path("code").asInt(0);
        if (code == 131047) {
            return "More than 24 hours have passed since the contact's last message: only the contact can resume the conversation (131047).";
        }
        String details = error.path("error_data").path("details").asString("");
        String message = details.isBlank() ? error.path("message").asString("") : details;
        if (message.isBlank()) {
            return unknown;
        }
        return code == 0 || message.contains(String.valueOf(code)) ? message : message + " (" + code + ")";
    }
}
