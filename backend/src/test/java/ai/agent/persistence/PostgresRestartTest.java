package ai.agent.persistence;

import ai.agent.AgentServerApplication;
import ai.agent.runs.Run;
import ai.agent.runs.RunStatus;
import ai.agent.runs.RunStore;
import ai.agent.support.DefaultApiKeyMockMvc;
import ai.agent.support.PostgresTestDatabase;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.data.message.ChatMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The application started twice over the same database, as a redeploy without volume: what the
 * first process stored is served by the second, and what it left running is closed.
 */
@Testcontainers(disabledWithoutDocker = true)
class PostgresRestartTest {

    private static final String ORDER_TOOL = """
            {"type":"function","function":{"name":"get_order_status","description":"Order status",
             "parameters":{"type":"object","properties":{"order_id":{"type":"string"}},"required":["order_id"]}}}""";

    @TempDir
    Path dataDir;

    private final HttpClient http = HttpClient.newHttpClient();
    private ConfigurableApplicationContext app;
    private String base;

    private void start() {
        app = new SpringApplicationBuilder(AgentServerApplication.class).run(
                "--server.port=0",
                "--agent.store.type=postgres",
                "--agent.store.database-url=" + PostgresTestDatabase.url(),
                "--agent.data-dir=" + dataDir);
        base = "http://localhost:" + app.getEnvironment().getProperty("local.server.port");
    }

    private void restart() {
        app.close();
        start();
    }

    @AfterEach
    void stop() {
        if (app != null) {
            app.close();
        }
    }

    private StubChatModel model() {
        return app.getBean(StubChatModel.class);
    }

    private HttpResponse<String> send(String method, String path, String json) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + DefaultApiKeyMockMvc.TEST_API_KEY)
                .header("Content-Type", "application/json");
        request.method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String ok(String method, String path, String json) throws Exception {
        HttpResponse<String> response = send(method, path, json);
        assertThat(response.statusCode()).as(method + " " + path + ": " + response.body()).isEqualTo(200);
        return response.body();
    }

    private String runStatus(String threadId, String runId) throws Exception {
        return JsonPath.read(ok("GET", "/v1/threads/" + threadId + "/runs/" + runId, null), "$.status");
    }

    @Test
    void conversationsAssistantsAndWaitingRunsSurviveARestart() throws Exception {
        PostgresTestDatabase.fresh();
        start();
        String assistantId = JsonPath.read(ok("POST", "/v1/assistants",
                "{\"model\":\"stub:stub-model\",\"instructions\":\"Ajude com pedidos.\",\"tools\":[" + ORDER_TOOL + "]}"), "$.id");

        // Sync contract: a client tool cycle
        String conversation = JsonPath.read(ok("POST", "/threads", null), "$.conversation_id");
        model().enqueueToolCalls(call("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        ok("POST", "/chat", "{\"conversation_id\":\"" + conversation + "\",\"prompt\":\"status do A-1001?\",\"assistant_id\":\"" + assistantId + "\"}");
        model().enqueueText("Seu pedido foi enviado.");
        ok("POST", "/tools/result", "{\"conversation_id\":\"" + conversation + "\",\"tool_name\":\"get_order_status\",\"tool_output\":\"shipped\",\"tool_call_id\":\"call_1\"}");
        String history = ok("GET", "/threads/" + conversation + "/history", null);

        // /v1: a run left waiting for the client
        String thread = JsonPath.read(ok("POST", "/v1/threads", "{\"messages\":[{\"role\":\"user\",\"content\":\"status do A-2002?\"}]}"), "$.id");
        model().enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-2002\"}"));
        String waiting = JsonPath.read(ok("POST", "/v1/threads/" + thread + "/runs", "{\"assistant_id\":\"" + assistantId + "\"}"), "$.id");
        await().atMost(Duration.ofSeconds(5)).until(() -> runStatus(thread, waiting).equals("requires_action"));

        // A run the process was still working on when it stopped
        String busyThread = JsonPath.read(ok("POST", "/v1/threads", null), "$.id");
        Run busy = app.getBean(RunStore.class).forThread(thread).getFirst()
                .withId("run_busy").withThreadId(busyThread).withStatus(RunStatus.IN_PROGRESS).withRequiredToolCalls(List.of());
        app.getBean(RunStore.class).save(busy);

        restart();

        assertThat(JsonPath.<String>read(ok("GET", "/v1/assistants/" + assistantId, null), "$.id")).isEqualTo(assistantId);
        assertThat(ok("GET", "/threads/" + conversation + "/history", null)).isEqualTo(history);
        assertThat(JsonPath.<List<String>>read(ok("GET", "/threads/summaries", null), "$[*].conversation_id"))
                .contains(conversation, thread, busyThread);

        String failed = ok("GET", "/v1/threads/" + busyThread + "/runs/run_busy", null);
        assertThat(JsonPath.<String>read(failed, "$.status")).isEqualTo("failed");
        assertThat(JsonPath.<String>read(failed, "$.last_error.code")).isEqualTo("server_error");

        model().enqueueText("O A-2002 está em separação.");
        ok("POST", "/v1/threads/" + thread + "/runs/" + waiting + "/submit_tool_outputs",
                "{\"tool_outputs\":[{\"tool_call_id\":\"call_9\",\"output\":\"picking\"}]}");
        await().atMost(Duration.ofSeconds(5)).until(() -> runStatus(thread, waiting).equals("completed"));

        model().enqueueText("Mais alguma coisa?");
        ok("POST", "/chat", "{\"conversation_id\":\"" + conversation + "\",\"prompt\":\"obrigado\",\"assistant_id\":\"" + assistantId + "\"}");
        List<ChatMessage> sent = model().lastRequest().messages();
        assertThat(sent).hasSize(6); // system, user, tool call, tool result, answer, new user message
    }

    @Test
    void healthStaysUpWhileStorageFails() throws Exception {
        PostgresTestDatabase.fresh();
        start();
        app.getBean(PostgresDatabase.class).close();

        HttpResponse<String> threads = send("GET", "/threads", null);
        assertThat(threads.statusCode()).isEqualTo(503);
        assertThat(JsonPath.<String>read(threads.body(), "$.error.code")).isEqualTo("service_unavailable");
        assertThat(threads.body()).doesNotContain("jdbc").doesNotContain(PostgresTestDatabase.container().getPassword());
        assertThat(send("GET", "/health", null).statusCode()).isEqualTo(200);
    }

    @Test
    void imageOfAMessageSurvivesARestart() throws Exception {
        PostgresTestDatabase.fresh();
        start();
        String png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=";
        String conversation = JsonPath.read(ok("POST", "/threads", null), "$.conversation_id");
        model().enqueueText("Um pixel branco.");
        ok("POST", "/chat", "{\"conversation_id\":\"" + conversation + "\",\"prompt\":\"o que é?\",\"images\":[\"data:image/png;base64,"
                + png + "\"]}");
        String path = JsonPath.read(ok("GET", "/threads/" + conversation + "/history", null), "$[0].images[0]");

        restart();

        HttpResponse<byte[]> media = http.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Authorization", "Bearer " + DefaultApiKeyMockMvc.TEST_API_KEY).build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(media.statusCode()).isEqualTo(200);
        assertThat(media.headers().firstValue("Content-Type")).contains("image/png");
        assertThat(media.body()).isEqualTo(java.util.Base64.getDecoder().decode(png));

        model().enqueueText("Branco.");
        ok("POST", "/chat", "{\"conversation_id\":\"" + conversation + "\",\"prompt\":\"e a cor?\"}");
        dev.langchain4j.data.message.UserMessage first = (dev.langchain4j.data.message.UserMessage) model().lastRequest().messages().stream()
                .filter(dev.langchain4j.data.message.UserMessage.class::isInstance).findFirst().orElseThrow();
        assertThat(first.contents()).last().isInstanceOfSatisfying(dev.langchain4j.data.message.ImageContent.class,
                image -> assertThat(image.image().base64Data()).isEqualTo(png));
    }
}
