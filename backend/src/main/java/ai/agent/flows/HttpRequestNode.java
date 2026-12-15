package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * GET, POST, PUT or DELETE on {@code url}, or on {@code path} of an HTTP {@code connection}, with {@code headers},
 * {@code body} and {@code timeout_seconds}; text fields take expressions. Goes out through port 0 with
 * {@code msg.statusCode}, {@code msg.headers} and {@code msg.payload} (JSON when the content type is JSON): a 4xx or
 * 5xx is not a failure. Network errors, timeouts, blocked destinations and large responses are.
 */
public class HttpRequestNode implements FlowNodeType {

    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "DELETE");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final FlowHttpClient http;
    private final FlowConnectionService connections;
    private final FlowSettings settings;

    public HttpRequestNode(FlowHttpClient http, FlowConnectionService connections, FlowSettings settings) {
        this.http = http;
        this.connections = connections;
        this.settings = settings;
    }

    @Override
    public String type() {
        return "http-request";
    }

    @Override
    public List<String> validate(JsonNode config) {
        List<String> problems = new ArrayList<>();
        if (config == null || !config.isObject()) {
            problems.add("needs method and url, or a connection and path");
            return problems;
        }
        if (!METHODS.contains(config.path("method").asString("GET").toUpperCase(Locale.ROOT))) {
            problems.add("method must be GET, POST, PUT or DELETE");
        }
        String connection = config.path("connection").asString("");
        String url = config.path("url").asString("");
        if (!connection.isEmpty() && !url.isEmpty()) {
            problems.add("use url or connection, not both");
        } else if (!connection.isEmpty()) {
            connections.list().stream().filter(c -> c.id().equals(connection)).findFirst().ifPresentOrElse(
                    c -> {
                        if (c.type() != FlowConnection.Type.HTTP) {
                            problems.add("connection '" + connection + "' is not an http connection");
                        }
                    },
                    () -> problems.add("connection '" + connection + "' does not exist"));
        } else if (url.isEmpty()) {
            problems.add("needs url, or a connection and path");
        } else if (!Expressions.has(url)) {
            try {
                URI uri = new URI(url);
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
                if (!scheme.equals("http") && !scheme.equals("https") || uri.getHost() == null) {
                    problems.add("url must be an http or https URL with a host");
                }
            } catch (URISyntaxException e) {
                problems.add("url is invalid: " + e.getReason());
            }
        }
        JsonNode headers = config.get("headers");
        if (headers != null && !headers.isNull()) {
            if (!headers.isObject() || headers.values().stream().anyMatch(v -> !v.isString())) {
                problems.add("headers must be an object of texts");
            }
        }
        JsonNode timeout = config.get("timeout_seconds");
        if (timeout != null && !timeout.isNull()) {
            if (!timeout.isNumber() || timeout.asDouble() <= 0 || timeout.asDouble() > settings.timeout().toSeconds()) {
                problems.add("timeout_seconds must be a number above 0 and up to " + settings.timeout().toSeconds()
                        + " (AGENT_FLOWS_TIMEOUT)");
            }
        }
        return problems;
    }

    @Override
    public NodeResult run(ObjectNode msg, JsonNode config, NodeContext ctx) {
        String method = config.path("method").asString("GET").toUpperCase(Locale.ROOT);
        Expressions ex = ctx.expressions();
        Map<String, String> headers = new LinkedHashMap<>();
        Set<String> sensitive = Set.of();
        URI uri;
        String connectionId = config.path("connection").asString("");
        if (!connectionId.isEmpty()) {
            FlowConnection connection = connections.list().stream().filter(c -> c.id().equals(connectionId)).findFirst()
                    .orElseThrow(() -> new NodeFailure("The connection '" + connectionId + "' no longer exists"));
            uri = FlowConnectionService.join(connection.http().baseUrl(), ex.text(config.path("path").asString(""), msg));
            headers.putAll(connection.http().headers());
            Map<String, String> auth = connections.authHeaders(connection, ctx.secrets());
            sensitive = auth.keySet();
            headers.putAll(nodeHeaders(config, msg, ex));
            headers.putAll(auth);
        } else {
            String url = ex.text(config.path("url").asString(""), msg);
            try {
                uri = new URI(url.strip());
            } catch (URISyntaxException e) {
                throw new NodeFailure("Invalid URL '" + url + "': " + e.getReason());
            }
            headers.putAll(nodeHeaders(config, msg, ex));
        }

        byte[] body = null;
        String contentType = null;
        JsonNode bodyTemplate = config.get("body");
        if (bodyTemplate != null && !bodyTemplate.isNull() && !method.equals("GET")) {
            JsonNode value = ex.resolve(bodyTemplate, msg);
            String given = headers.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase("Content-Type"))
                    .map(Map.Entry::getValue).findFirst().orElse(null);
            if (value.isString()) {
                body = value.stringValue().getBytes(StandardCharsets.UTF_8);
                contentType = given != null ? given : "text/plain; charset=UTF-8";
            } else {
                body = JSON.writeValueAsBytes(value);
                contentType = given != null ? given : "application/json";
            }
            headers.keySet().removeIf(k -> k.equalsIgnoreCase("Content-Type"));
        }

        Duration configured = config.hasNonNull("timeout_seconds")
                ? Duration.ofMillis((long) (config.get("timeout_seconds").asDouble() * 1000))
                : settings.httpTimeout();
        Duration timeout = FlowConnectionService.timeout(configured, ctx.remaining());
        if (timeout.isZero()) {
            throw new NodeFailure("No time left in the flow for the request");
        }
        FlowHttpClient.Response response = http.send(new FlowHttpClient.Request(method, uri, headers, sensitive, body, contentType, timeout));

        msg.put("statusCode", response.status());
        ObjectNode outHeaders = msg.putObject("headers");
        response.headers().forEach(outHeaders::put);
        msg.set("payload", payload(response));
        return NodeResult.to(0, msg);
    }

    private static Map<String, String> nodeHeaders(JsonNode config, ObjectNode msg, Expressions ex) {
        Map<String, String> out = new LinkedHashMap<>();
        JsonNode headers = config.get("headers");
        if (headers != null && headers.isObject()) {
            for (Map.Entry<String, JsonNode> e : headers.properties()) {
                String value = ex.text(e.getValue().asString(""), msg);
                if (value.contains("\r") || value.contains("\n")) {
                    throw new NodeFailure("The header " + e.getKey() + " has a line break");
                }
                out.put(e.getKey(), value);
            }
        }
        return out;
    }

    private static JsonNode payload(FlowHttpClient.Response response) {
        String text = new String(response.body(), StandardCharsets.UTF_8);
        String type = response.contentType() == null ? "" : response.contentType().toLowerCase(Locale.ROOT);
        String mime = type.split(";")[0].strip();
        if ((mime.equals("application/json") || mime.endsWith("+json")) && !text.isBlank()) {
            try {
                return JSON.readTree(text);
            } catch (RuntimeException e) {
                return JsonNodeFactory.instance.stringNode(text);
            }
        }
        return JsonNodeFactory.instance.stringNode(text);
    }
}
