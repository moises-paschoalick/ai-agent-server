package ai.agent.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** An MCP server over Streamable HTTP, with sessions, as the servers of the 2025 protocol. */
public class FakeMcp implements AutoCloseable {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    /** Methods received, in order, and the arguments of the calls ("tool arguments"). */
    public final List<String> methods = new CopyOnWriteArrayList<>();
    public final List<String> calls = new CopyOnWriteArrayList<>();
    public final List<String> authorizations = new CopyOnWriteArrayList<>();
    public final List<Map<String, Object>> tools = new CopyOnWriteArrayList<>();
    /** Needed in Authorization when set. */
    public volatile String token;
    public volatile boolean sse;
    /** Status of every request, 0 to answer normally; {@link #location} goes with a redirect. */
    public volatile int status;
    public volatile String location;
    /** Sessions the server forgot: the next call answers 404 once. */
    public volatile boolean expireSession;
    public volatile long callDelayMs;
    /** Content of the result of a call; null echoes the arguments. */
    public volatile List<Map<String, Object>> content;
    public volatile boolean toolError;

    private final HttpServer server;

    public FakeMcp() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newCachedThreadPool(Thread.ofPlatform().daemon().factory()));
        server.createContext("/", this::handle);
        server.start();
        reset();
    }

    public final void reset() {
        methods.clear();
        calls.clear();
        authorizations.clear();
        tools.clear();
        tool("search", "Searches the catalog.", true);
        tool("remove", "Removes an item.", false);
        token = null;
        sse = false;
        status = 0;
        location = null;
        expireSession = false;
        callDelayMs = 0;
        content = null;
        toolError = false;
    }

    public final void tool(String name, String description, boolean readOnly) {
        tool(name, description, readOnly, Map.of("type", "object",
                "properties", Map.of("query", Map.of("type", "string", "description", "What to look for")), "required", List.of("query")));
    }

    public final void tool(String name, String description, boolean readOnly, Map<String, Object> schema) {
        tools.removeIf(t -> name.equals(t.get("name")));
        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("name", name);
        tool.put("description", description);
        tool.put("inputSchema", schema);
        tool.put("annotations", Map.of("readOnlyHint", readOnly));
        tools.add(tool);
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public URI url() {
        return url("127.0.0.1");
    }

    public URI url(String host) {
        return URI.create("http://" + host + ":" + port() + "/mcp");
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            JsonNode message = MAPPER.readTree(exchange.getRequestBody().readAllBytes());
            String method = message.path("method").asString("");
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            methods.add(method);
            if (authorization != null) {
                authorizations.add(authorization);
            }
            if (status != 0) {
                if (location != null) {
                    exchange.getResponseHeaders().set("Location", location);
                }
                exchange.sendResponseHeaders(status, -1);
                return;
            }
            if (token != null && !("Bearer " + token).equals(authorization)) {
                send(exchange, 401, "{\"error\":\"bad token " + authorization + "\"}", false);
                return;
            }
            if (!message.has("id")) {
                exchange.sendResponseHeaders(202, -1);
                return;
            }
            switch (method) {
                case "initialize" -> {
                    exchange.getResponseHeaders().set("Mcp-Session-Id", "session-" + methods.size());
                    result(exchange, message, Map.of("protocolVersion", "2025-06-18", "capabilities", Map.of("tools", Map.of()),
                            "serverInfo", Map.of("name", "fake", "version", "1")));
                }
                case "tools/list" -> result(exchange, message, Map.of("tools", new ArrayList<>(tools)));
                case "tools/call" -> call(exchange, message);
                default -> send(exchange, 200, MAPPER.writeValueAsString(Map.of("jsonrpc", "2.0", "id", message.get("id"),
                        "error", Map.of("code", -32601, "message", "Method not found"))), false);
            }
        }
    }

    private void call(HttpExchange exchange, JsonNode message) throws IOException {
        if (expireSession) {
            expireSession = false;
            send(exchange, 404, "", false);
            return;
        }
        String arguments = message.path("params").path("arguments").toString();
        calls.add(message.path("params").path("name").asString("") + " " + arguments);
        if (callDelayMs > 0) {
            try {
                Thread.sleep(callDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        result(exchange, message, Map.of("isError", toolError,
                "content", content != null ? content : List.of(Map.of("type", "text", "text", "echo " + arguments))));
    }

    private void result(HttpExchange exchange, JsonNode message, Map<String, Object> result) throws IOException {
        send(exchange, 200, MAPPER.writeValueAsString(Map.of("jsonrpc", "2.0", "id", message.get("id"), "result", result)), sse);
    }

    private static void send(HttpExchange exchange, int status, String body, boolean sse) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", sse ? "text/event-stream" : "application/json");
        byte[] bytes = (sse ? "event: message\ndata: " + body + "\n\n" : body).getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
