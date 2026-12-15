package ai.agent.flows;

import ai.agent.security.SecretCipher;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ai.agent.flows.TestFlows.*;
import static org.assertj.core.api.Assertions.assertThat;

class HttpRequestNodeTest {

    private static final String TOKEN = "tok-super-secret-123";

    @TempDir
    Path dir;

    private HttpServer server;
    private String base;
    private FlowHttpClient client;
    private FlowConnectionService connections;
    private InMemoryFlowConnectionStore connectionStore;
    private FlowExecutor executor;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/orders/A1", ex -> send(ex, 200, "application/json", "{\"id\":\"A1\",\"status\":\"sent\"}"));
        server.createContext("/missing", ex -> send(ex, 404, "application/json", "{\"error\":\"not found\"}"));
        server.createContext("/text", ex -> send(ex, 200, "text/plain", "hello"));
        server.createContext("/echo", ex -> send(ex, 200, "application/json",
                "{\"method\":\"" + ex.getRequestMethod() + "\",\"authorization\":\"" + ex.getRequestHeaders().getFirst("Authorization")
                        + "\",\"body\":" + quote(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8))
                        + ",\"contentType\":\"" + ex.getRequestHeaders().getFirst("Content-Type") + "\"}"));
        server.createContext("/slow", ex -> {
            sleep(2000);
            send(ex, 200, "text/plain", "late");
        });
        server.createContext("/big", ex -> send(ex, 200, "text/plain", "x".repeat(5 * 1024 * 1024)));
        server.createContext("/big-chunked", ex -> {
            ex.getResponseHeaders().set("Content-Type", "text/plain");
            ex.sendResponseHeaders(200, 0);
            try (OutputStream out = ex.getResponseBody()) {
                byte[] chunk = new byte[64 * 1024];
                for (int i = 0; i < 80; i++) {
                    out.write(chunk);
                }
            } catch (IOException ignored) {
                // the client stops reading
            }
        });
        server.createContext("/to-internal", ex -> {
            ex.getResponseHeaders().set("Location", "http://127.0.0.1:" + server.getAddress().getPort() + "/orders/A1");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.createContext("/to-allowed", ex -> {
            ex.getResponseHeaders().set("Location", "/orders/A1");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.start();
        base = "http://localhost:" + server.getAddress().getPort();

        FlowSettings d = FlowSettings.defaults();
        FlowSettings settings = new FlowSettings(true, Set.of("localhost"), d.env(), d.executionRetention(), 20, Duration.ofSeconds(30), 200,
                d.maxMsgBytes(), d.httpMaxBytes(), Duration.ofSeconds(5), d.postgresStatementTimeout(), d.postgresMaxRows(), d.memoryExecutions());
        client = new FlowHttpClient(settings);
        connectionStore = new InMemoryFlowConnectionStore(dir.toString(), Clock.systemUTC());
        SecretCipher cipher = new SecretCipher(Base64.getEncoder().encodeToString(new byte[32]));
        connections = new FlowConnectionService(connectionStore, new InMemoryFlowStore(dir.toString(), Clock.systemUTC()), cipher, client,
                settings, Clock.systemUTC(), ServerDatabase.none(), new PostgresPools());
        executor = new FlowExecutor(registry(new HttpRequestNode(client, connections, settings)), settings, expressions(), Clock.systemUTC());
    }

    @AfterEach
    void stop() throws IOException {
        server.stop(0);
        client.close();
    }

    private FlowRun run(String nodeConfig, boolean errorPort) {
        FlowGraph.Node http = errorPort ? nodeWithErrorPort("http", "http-request", nodeConfig) : node("http", "http-request", nodeConfig);
        FlowGraph g = graph("get_order", List.of(http, node("out", "tool-output", "{\"path\":\"msg\"}"),
                        node("err", "tool-output", "{\"path\":\"msg.error\"}")),
                List.of(edge("trigger", "0", "http"), edge("http", "0", "out"), edge("http", "error", "err")));
        if (!errorPort) {
            g = new FlowGraph(g.trigger(), g.nodes(), g.edges().subList(0, 2));
        }
        new FlowGraphValidator(executor.registry(), expressions()).validate(g);
        return executor.execute(g, json("{\"id\":\"A1\"}"), () -> false, s -> s);
    }

    @Test
    void getWithExpressionInTheUrlAndJsonPayload() {
        FlowRun r = run("{\"method\":\"GET\",\"url\":\"" + base + "/orders/{{msg.payload.id}}\"}", false);
        JsonNode msg = json(r.result());
        assertThat(msg.get("statusCode").asInt()).isEqualTo(200);
        assertThat(msg.get("payload")).isEqualTo(json("{\"id\":\"A1\",\"status\":\"sent\"}"));
        assertThat(msg.get("headers").get("content-type").asString()).isEqualTo("application/json");
    }

    @Test
    void notFoundGoesThroughPortZero() {
        FlowRun r = run("{\"url\":\"" + base + "/missing\"}", true);
        assertThat(r.status()).isEqualTo(FlowExecution.Status.SUCCESS);
        assertThat(json(r.result()).get("statusCode").asInt()).isEqualTo(404);
        assertThat(r.steps().get(1).port()).isEqualTo("0");
    }

    @Test
    void textPayloadAndBodiesForEveryMethod() {
        assertThat(json(run("{\"url\":\"" + base + "/text\"}", false).result()).get("payload").asString()).isEqualTo("hello");
        for (String method : new String[]{"POST", "PUT", "DELETE"}) {
            JsonNode echo = json(run("{\"method\":\"" + method + "\",\"url\":\"" + base + "/echo\",\"body\":{\"id\":\"{{msg.payload.id}}\",\"n\":1}}", false)
                    .result()).get("payload");
            assertThat(echo.get("method").asString()).isEqualTo(method);
            assertThat(json(echo.get("body").asString())).isEqualTo(json("{\"id\":\"A1\",\"n\":1}"));
            assertThat(echo.get("contentType").asString()).isEqualTo("application/json");
        }
    }

    @Test
    void timeoutGoesToTheErrorPort() {
        FlowRun r = run("{\"url\":\"" + base + "/slow\",\"timeout_seconds\":0.3}", true);
        assertThat(r.status()).isEqualTo(FlowExecution.Status.SUCCESS);
        assertThat(json(r.result()).get("message").asString()).contains("timeout of 300ms");
        assertThat(r.steps().get(1).port()).isEqualTo("error");
    }

    @Test
    void largeResponsesAreRefused() {
        FlowRun withLength = run("{\"url\":\"" + base + "/big\"}", true);
        assertThat(json(withLength.result()).get("message").asString()).contains("AGENT_FLOWS_HTTP_MAX_BYTES");
        FlowRun chunked = run("{\"url\":\"" + base + "/big-chunked\"}", true);
        assertThat(json(chunked.result()).get("message").asString()).contains("AGENT_FLOWS_HTTP_MAX_BYTES");
        assertThat(chunked.steps().toString()).doesNotContain("xxxxxxxx");
    }

    @Test
    void cloudMetadataIsBlockedWithoutLeavingTheServer() {
        FlowRun r = run("{\"url\":\"http://169.254.169.254/latest/meta-data\"}", true);
        assertThat(json(r.result()).get("message").asString()).contains("Blocked destination").contains("link-local");
        FlowRun noPort = run("{\"url\":\"http://[::ffff:127.0.0.1]:8080/\"}", false);
        assertThat(noPort.status()).isEqualTo(FlowExecution.Status.ERROR);
        assertThat(noPort.result()).contains("Blocked destination");
    }

    @Test
    void redirectToAnInternalAddressIsNotFollowed() {
        FlowRun r = run("{\"url\":\"" + base + "/to-internal\"}", true);
        assertThat(json(r.result()).get("message").asString()).contains("Blocked destination").contains("127.0.0.1");
        FlowRun allowed = run("{\"url\":\"" + base + "/to-allowed\"}", true);
        assertThat(json(allowed.result()).get("payload").get("status").asString()).isEqualTo("sent");
    }

    @Test
    void onlyHttpAndHttps() {
        FlowRun r = run("{\"url\":\"{{msg.payload.id}}\"}", true);
        assertThat(json(r.result()).get("message").asString()).contains("Only http and https");
    }

    @Test
    void connectionGivesBaseUrlAndAuthAndTheSecretIsMasked() throws IOException {
        FlowConnection c = connections.create(new FlowConnectionViews.Request("shop", "http",
                new FlowConnectionViews.HttpRequest(base, new FlowConnectionViews.AuthRequest("bearer", null, null, TOKEN), Map.of("Accept", "application/json")),
                null));
        FlowRun r = run("{\"method\":\"POST\",\"connection\":\"" + c.id() + "\",\"path\":\"/echo\",\"body\":\"{{msg.payload.id}}\"}", false);
        JsonNode echo = json(r.result()).get("payload");
        assertThat(echo.get("authorization").asString()).isEqualTo("Bearer " + ExecutionSecrets.MASK);
        assertThat(echo.get("contentType").asString()).startsWith("text/plain");
        assertThat(r.result()).doesNotContain(TOKEN);
        assertThat(r.steps().toString()).doesNotContain(TOKEN);
        assertThat(Files.readString(dir.resolve(InMemoryFlowConnectionStore.FILE_NAME))).doesNotContain(TOKEN);
        assertThat(FlowConnectionViews.View.of(connectionStore.find(c.id()).orElseThrow()).toString()).doesNotContain(TOKEN);
    }

    @Test
    void basicAndHeaderAuth() {
        FlowConnection basic = connections.create(new FlowConnectionViews.Request("basic", "http",
                new FlowConnectionViews.HttpRequest(base, new FlowConnectionViews.AuthRequest("basic", "ana", null, "pass-word-1"), null), null));
        FlowRun r = run("{\"connection\":\"" + basic.id() + "\",\"path\":\"/echo\"}", false);
        assertThat(json(r.result()).get("payload").get("authorization").asString()).isEqualTo("Basic " + ExecutionSecrets.MASK);
        assertThat(r.result()).doesNotContain(Base64.getEncoder().encodeToString("ana:pass-word-1".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void pathCannotLeaveTheConnectionHost() {
        FlowConnection c = connections.create(new FlowConnectionViews.Request("shop2", "http",
                new FlowConnectionViews.HttpRequest(base, new FlowConnectionViews.AuthRequest("none", null, null, null), null), null));
        FlowRun r = run("{\"connection\":\"" + c.id() + "\",\"path\":\"https://evil.test/x\"}", true);
        assertThat(json(r.result()).get("message").asString()).contains("relative");
    }

    @Test
    void editingWithoutTheSecretKeepsItAndTestingReturnsOnlyTheStatus() {
        FlowConnection c = connections.create(new FlowConnectionViews.Request("keep", "http",
                new FlowConnectionViews.HttpRequest(base, new FlowConnectionViews.AuthRequest("bearer", null, null, TOKEN), null), null));
        FlowConnection edited = connections.update(c.id(), new FlowConnectionViews.Request("keep-renamed", null,
                new FlowConnectionViews.HttpRequest(null, new FlowConnectionViews.AuthRequest(null, null, null, null), Map.of("X-Env", "prod")), null));
        assertThat(edited.encryptedSecret()).isEqualTo(c.encryptedSecret());
        assertThat(edited.http().baseUrl()).isEqualTo(base);
        assertThat(FlowConnectionViews.View.of(edited).http().auth().secretSet()).isTrue();

        FlowConnectionViews.TestResult ok = connections.testHttp(edited, "/missing");
        assertThat(ok.ok()).isTrue();
        assertThat(ok.status()).isEqualTo(404);
        FlowConnectionViews.TestResult blocked = connections.testHttp(connections.create(new FlowConnectionViews.Request("meta", "http",
                new FlowConnectionViews.HttpRequest("http://169.254.169.254", new FlowConnectionViews.AuthRequest("none", null, null, null), null),
                null)), "/");
        assertThat(blocked.ok()).isFalse();
        assertThat(blocked.error()).contains("Blocked destination");
    }

    @Test
    void connectionValidation() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> connections.create(new FlowConnectionViews.Request("x", "http",
                new FlowConnectionViews.HttpRequest(base, new FlowConnectionViews.AuthRequest("bearer", null, null, null), null), null)))
                .hasMessageContaining("secret is required");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> connections.create(new FlowConnectionViews.Request("x", "http",
                new FlowConnectionViews.HttpRequest(base, null, Map.of("Authorization", "Bearer abc")), null)))
                .hasMessageContaining("use auth");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> connections.create(new FlowConnectionViews.Request("x", "http",
                new FlowConnectionViews.HttpRequest("ftp://host", null, null), null)))
                .hasMessageContaining("http or https");
        connections.create(new FlowConnectionViews.Request("same", "http", new FlowConnectionViews.HttpRequest(base, null, null), null));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> connections.create(new FlowConnectionViews.Request("SAME", "http",
                new FlowConnectionViews.HttpRequest(base, null, null), null))).isInstanceOf(ai.agent.errors.ConflictException.class);
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static void send(HttpExchange ex, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        } catch (IOException ignored) {
            // the client may stop reading
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
