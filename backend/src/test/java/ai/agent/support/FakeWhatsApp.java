package ai.agent.support;

import ai.agent.channels.whatsapp.WhatsAppSignature;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Meta's Graph API for tests: one number, media and scripted failures; and the notifications Meta would send. */
public class FakeWhatsApp implements AutoCloseable {

    public static final String TOKEN = "EAAtokenfalso0123456789abcdefghijWXYZ";
    public static final String APP_SECRET = "0123456789abcdef0123456789abcdef";
    public static final String PHONE_ID = "106540352242922";

    /** A call by its kind: number, text, audio, read, upload, media or download. */
    public record Call(String kind, String path, JsonNode body) {}

    private record Failure(int status, int code, String message, Integer retryAfter) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpServer server;
    private final Map<String, Deque<Failure>> failures = new ConcurrentHashMap<>();
    public final List<Call> calls = new CopyOnWriteArrayList<>();
    public final Map<String, byte[]> files = new ConcurrentHashMap<>();
    /** The texts accepted, in order (a refused call is in {@link #calls} only). */
    public final List<String> texts = new CopyOnWriteArrayList<>();

    public FakeWhatsApp() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", this::handle);
        server.start();
    }

    public String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    public void reset() {
        failures.clear();
        calls.clear();
        files.clear();
        texts.clear();
    }

    public void failNext(String kind, int status, int code, String message, Integer retryAfter) {
        failures.computeIfAbsent(kind, k -> new ConcurrentLinkedDeque<>()).add(new Failure(status, code, message, retryAfter));
    }

    /** The next call works; what was scripted after it waits for the following one. */
    public void passNext(String kind) {
        failNext(kind, 0, 0, "", null);
    }

    public List<JsonNode> bodies(String kind) {
        return calls.stream().filter(c -> c.kind().equals(kind)).map(Call::body).toList();
    }


    /** A notification with {@code message} (JSON fields after id, from and type) of a person with a visible number. */
    public static String notification(String phoneId, String wamid, String from, String fields) {
        return envelope(phoneId, "\"contacts\":[{\"profile\":{\"name\":\"Ana\"},\"wa_id\":\"" + from + "\",\"user_id\":\"BR.77\"}],"
                + "\"messages\":[{\"from\":\"" + from + "\",\"from_user_id\":\"BR.77\",\"id\":\"" + wamid + "\",\"timestamp\":\"1793000000\"," + fields + "}]");
    }

    public static String envelope(String phoneId, String value) {
        return "{\"object\":\"whatsapp_business_account\",\"entry\":[{\"id\":\"1\",\"changes\":[{\"field\":\"messages\",\"value\":{"
                + "\"messaging_product\":\"whatsapp\",\"metadata\":{\"display_phone_number\":\"5511900000000\",\"phone_number_id\":\"" + phoneId + "\"},"
                + value + "}}]}]}";
    }

    /** The notice that a message sent with {@code tag} was accepted and then not delivered. */
    public static String undelivered(String tag, int code, String message) {
        return envelope(PHONE_ID, "\"statuses\":[{\"id\":\"wamid.saida\",\"status\":\"failed\",\"timestamp\":\"1793000000\",\"recipient_id\":\"5511900000001\","
                + "\"biz_opaque_callback_data\":\"" + tag + "\",\"errors\":[{\"code\":" + code + ",\"title\":\"" + message + "\",\"message\":\"" + message
                + "\",\"error_data\":{\"details\":\"" + message + "\"}}]}]");
    }

    public static String text(String text) {
        return "\"type\":\"text\",\"text\":{\"body\":" + JSON.writeValueAsString(text) + "}";
    }

    public static String signature(String body) {
        return WhatsAppSignature.of(body.getBytes(StandardCharsets.UTF_8), APP_SECRET);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        byte[] bytes = exchange.getRequestBody().readAllBytes();
        String type = exchange.getRequestHeaders().getFirst("Content-Type");
        JsonNode body = type != null && type.startsWith("application/json") ? JSON.readTree(bytes)
                : JSON.createObjectNode().put("raw", new String(bytes, StandardCharsets.ISO_8859_1));
        String kind = kind(exchange.getRequestMethod(), path, body);
        calls.add(new Call(kind, exchange.getRequestURI().toString(), body));
        if (!("Bearer " + TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            error(exchange, new Failure(401, 190, "Invalid OAuth access token", null));
            return;
        }
        // An upload of unknown size (in chunks) may not be accepted by Meta
        if (exchange.getRequestMethod().equals("POST") && !exchange.getRequestHeaders().containsKey("Content-Length")) {
            error(exchange, new Failure(411, 100, "Content-Length is missing", null));
            return;
        }
        Deque<Failure> scripted = failures.get(kind);
        Failure failure = scripted == null ? null : scripted.poll();
        if (failure != null && failure.status() > 0) {
            error(exchange, failure);
            return;
        }
        String id = path.substring(path.lastIndexOf('/') + 1);
        switch (kind) {
            case "number" -> answer(exchange, 200, "{\"display_phone_number\":\"+55 11 90000-0000\",\"verified_name\":\"Loja Teste\",\"id\":\"" + PHONE_ID + "\"}");
            case "media" -> {
                if (files.containsKey(id)) {
                    answer(exchange, 200, "{\"messaging_product\":\"whatsapp\",\"url\":\"" + url() + "/files/" + id + "\",\"id\":\"" + id + "\"}");
                } else {
                    error(exchange, new Failure(400, 100, "Unsupported get request. Object with ID '" + id + "' does not exist", null));
                }
            }
            case "download" -> {
                exchange.sendResponseHeaders(200, 0);
                try (var out = exchange.getResponseBody()) {
                    out.write(files.get(id));
                } catch (IOException e) {
                    // the client gave up
                }
            }
            case "upload" -> answer(exchange, 200, "{\"id\":\"media-1\"}");
            case "read" -> answer(exchange, 200, "{\"success\":true}");
            default -> {
                if (kind.equals("text")) {
                    texts.add(body.path("text").path("body").asString());
                }
                answer(exchange, 200, "{\"messaging_product\":\"whatsapp\",\"messages\":[{\"id\":\"wamid.saida\"}]}");
            }
        }
    }

    private static String kind(String method, String path, JsonNode body) {
        if (path.startsWith("/files/")) {
            return "download";
        }
        if (method.equals("GET")) {
            return path.endsWith("/" + PHONE_ID) ? "number" : "media";
        }
        return path.endsWith("/media") ? "upload" : body.path("status").asString("").equals("read") ? "read" : body.path("type").asString("");
    }

    private static void error(HttpExchange exchange, Failure f) throws IOException {
        if (f.retryAfter() != null) {
            exchange.getResponseHeaders().add("Retry-After", f.retryAfter().toString());
        }
        answer(exchange, f.status(), "{\"error\":{\"message\":" + JSON.writeValueAsString(f.message()) + ",\"type\":\"OAuthException\",\"code\":" + f.code() + "}}");
    }

    private static void answer(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
