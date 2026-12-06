package ai.agent.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** A Bot API server for tests: one bot, updates confirmed by offset, members of a group and scripted failures. */
public class FakeTelegram implements AutoCloseable {

    public static final String TOKEN = "4242:token-de-teste_ABC";
    public static final long BOT_ID = 4242;

    public record Sent(String chatId, String text) {}

    /** A voice or audio file received, by the method that brought it. */
    public record Uploaded(String method, String chatId, String content) {}

    public record Call(String method, JsonNode body) {}

    private record Failure(int code, String description, Integer retryAfter, long delayMs) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpServer server;
    private final TreeMap<Long, String> updates = new TreeMap<>();
    private final Map<String, Deque<Failure>> failures = new ConcurrentHashMap<>();
    private final Map<String, Failure> permanent = new ConcurrentHashMap<>();
    public final List<Sent> sent = new CopyOnWriteArrayList<>();
    public final List<Uploaded> uploads = new CopyOnWriteArrayList<>();
    /** Content of the files that can be downloaded, by file id. */
    public final Map<String, byte[]> files = new ConcurrentHashMap<>();
    public final List<Call> calls = new CopyOnWriteArrayList<>();
    public final Map<String, String> members = new ConcurrentHashMap<>();
    public volatile String webhook = "";
    public volatile long botId = BOT_ID;
    public volatile String token = TOKEN;
    private long nextUpdate = 100;

    public FakeTelegram() {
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

    public synchronized void reset() {
        updates.clear();
        failures.clear();
        permanent.clear();
        sent.clear();
        uploads.clear();
        files.clear();
        calls.clear();
        members.clear();
        webhook = "";
        botId = BOT_ID;
        token = TOKEN;
    }

    /** A text sent by {@code userId} to the bot; returns the update id. */
    public long text(String userId, String text) {
        return update("""
                {"chat":{"id":%s,"type":"private"},"from":{"id":%s,"first_name":"Ana","last_name":"Lima"},"text":%s}"""
                .formatted(userId, userId, JSON.writeValueAsString(text)));
    }

    /** A message with {@code fields} (such as {@code "voice":{...}}) sent by {@code userId} to the bot. */
    public long media(String userId, String fields) {
        return update("{\"chat\":{\"id\":%s,\"type\":\"private\"},\"from\":{\"id\":%s,\"first_name\":\"Ana\"},%s}".formatted(userId, userId, fields));
    }

    public synchronized long update(String messageJson) {
        long id = nextUpdate++;
        redeliver(id, messageJson);
        return id;
    }

    public synchronized void redeliver(long id, String messageJson) {
        updates.put(id, "{\"update_id\":" + id + ",\"message\":" + messageJson + "}");
    }

    public synchronized int pendingUpdates() {
        return updates.size();
    }

    public void failNext(String method, int code, String description, Integer retryAfter) {
        failures.computeIfAbsent(method, m -> new ConcurrentLinkedDeque<>()).add(new Failure(code, description, retryAfter, 0));
    }

    public void failAlways(String method, int code, String description) {
        permanent.put(method, new Failure(code, description, null, 0));
    }

    public void recover(String method) {
        permanent.remove(method);
    }

    /** The connection is closed without an answer, after the call had effect. */
    public void dropNext(String method) {
        failures.computeIfAbsent(method, m -> new ConcurrentLinkedDeque<>()).add(new Failure(-1, "", null, 0));
    }

    public long count(String method) {
        return calls.stream().filter(c -> c.method().equals(method)).count();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String[] path = exchange.getRequestURI().getPath().split("/");
        String method = path[path.length - 1];
        if (path[1].equals("file")) {
            download(exchange, path[2], method);
            return;
        }
        byte[] bytes = exchange.getRequestBody().readAllBytes();
        boolean multipart = exchange.getRequestHeaders().getFirst("Content-Type").startsWith("multipart/");
        JsonNode body = multipart ? form(new String(bytes, StandardCharsets.ISO_8859_1)) : JSON.readTree(bytes);
        calls.add(new Call(method, body));
        Failure failure = permanent.get(method);
        Deque<Failure> scripted = failures.get(method);
        if (failure == null && scripted != null) {
            failure = scripted.poll();
        }
        if (!path[1].equals("bot" + token)) {
            failure = new Failure(401, "Unauthorized", null, 0);
        }
        if (failure != null && failure.code() > 0) {
            answer(exchange, failure.code(), "{\"ok\":false,\"error_code\":" + failure.code() + ",\"description\":"
                    + JSON.writeValueAsString(failure.description())
                    + (failure.retryAfter() == null ? "" : ",\"parameters\":{\"retry_after\":" + failure.retryAfter() + "}") + "}");
            return;
        }
        String result = result(method, body);
        if (failure != null) {
            exchange.close();
            return;
        }
        answer(exchange, 200, "{\"ok\":true,\"result\":" + result + "}");
    }

    private String result(String method, JsonNode body) {
        switch (method) {
            case "getMe":
                return "{\"id\":" + botId + ",\"is_bot\":true,\"username\":\"teste_bot\"}";
            case "getWebhookInfo":
                return "{\"url\":\"" + webhook + "\"}";
            case "deleteWebhook":
                webhook = "";
                return "true";
            case "getUpdates":
                return poll(body);
            case "getChatMember":
                return "{\"status\":\"left\"}".replace("\"left\"", members.getOrDefault(body.path("user_id").asString(), "\"left\""));
            case "getFile":
                return "{\"file_path\":\"media/" + body.path("file_id").asString() + "\"}";
            case "sendVoice", "sendAudio":
                uploads.add(new Uploaded(method, body.path("chat_id").asString(), body.path("file").asString()));
                return "{\"message_id\":2}";
            case "sendMessage":
                sent.add(new Sent(body.path("chat_id").asString(), body.path("text").asString()));
                return "{\"message_id\":1}";
            default:
                return "true";
        }
    }

    private void download(HttpExchange exchange, String bot, String fileId) throws IOException {
        calls.add(new Call("download", JSON.createObjectNode().put("file_id", fileId)));
        byte[] content = files.get(fileId);
        if (!bot.equals("bot" + token) || content == null) {
            answer(exchange, 404, "{\"ok\":false}");
            return;
        }
        exchange.sendResponseHeaders(200, 0); // chunked: the size is not told
        try (var out = exchange.getResponseBody()) {
            out.write(content);
        } catch (IOException e) {
            // the client gave up
        }
    }

    /** {@code chat_id} and the content of the file, as {@code file}. */
    private static JsonNode form(String multipart) {
        var fields = JSON.createObjectNode();
        for (String part : multipart.split("--" + multipart.substring(2, multipart.indexOf("\r\n")))) {
            int content = part.indexOf("\r\n\r\n");
            if (content > 0) {
                fields.put(part.contains("filename=") ? "file" : "chat_id", part.substring(content + 4, part.length() - 2));
            }
        }
        return fields;
    }

    private String poll(JsonNode body) {
        long end = System.currentTimeMillis() + (body.path("timeout").asInt() > 0 ? 200 : 0);
        while (true) {
            synchronized (this) {
                if (body.has("offset")) {
                    updates.headMap(body.path("offset").asLong()).clear();
                }
                if (!updates.isEmpty() || System.currentTimeMillis() >= end) {
                    return "[" + String.join(",", new ArrayList<>(updates.values())) + "]";
                }
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                return "[]";
            }
        }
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
