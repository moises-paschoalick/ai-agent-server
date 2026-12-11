package ai.agent.channels;

import ai.agent.AgentServerApplication;
import ai.agent.support.DefaultApiKeyMockMvc;
import ai.agent.support.FakeTelegram;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Memory storage (channels in channels.json) restarted without the generated secrets key. */
class ChannelLostKeyTest {

    @TempDir
    Path dataDir;

    private final FakeTelegram telegram = new FakeTelegram();
    private final HttpClient http = HttpClient.newHttpClient();
    private ConfigurableApplicationContext app;

    private void start() {
        app = new SpringApplicationBuilder(AgentServerApplication.class).run("--server.port=0", "--agent.store.type=memory",
                "--agent.data-dir=" + dataDir, "--agent.telegram.api-url=" + telegram.url(), "--agent.secrets-key=",
                "--agent.channels.run-poll=20ms", "--agent.assistants.persist=true");
    }

    private String send(String method, String path, String json) throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(
                        URI.create("http://localhost:" + app.getEnvironment().getProperty("local.server.port") + path))
                .header("Authorization", "Bearer " + DefaultApiKeyMockMvc.TEST_API_KEY).header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return response.body();
    }

    private String status(String id) throws Exception {
        return JsonPath.read(send("GET", "/channels/" + id, ""), "$.connection.status");
    }

    @AfterEach
    void stop() {
        if (app != null) {
            app.close();
        }
        telegram.close();
    }

    @Test
    void aLostKeyLeavesTheChannelInErrorUntilTheTokenIsSetAgain() throws Exception {
        start();
        String assistant = JsonPath.read(send("POST", "/v1/assistants", "{\"model\":\"stub:stub-model\"}"), "$.id");
        String id = JsonPath.read(send("POST", "/channels", "{\"name\":\"Canal\",\"bot_token\":\"" + FakeTelegram.TOKEN
                + "\",\"assistant_id\":\"" + assistant + "\"}"), "$.id");
        send("POST", "/channels/" + id + "/activate", "{}");
        await().atMost(Duration.ofSeconds(5)).until(() -> status(id).equals("connected"));
        Path key = dataDir.resolve("secrets.key");
        String lost = Files.readString(key);
        app.close();
        Files.delete(key);

        start();

        String channel = send("GET", "/channels/" + id, "");
        assertThat(JsonPath.<String>read(channel, "$.connection.status")).isEqualTo("error");
        assertThat(JsonPath.<String>read(channel, "$.connection.error")).contains("missing", "AGENT_SECRETS_KEY", "secrets.key", "token");
        assertThat(key).doesNotExist();

        send("POST", "/channels/" + id + "/deactivate", "{}");
        send("POST", "/channels/" + id, "{\"bot_token\":\"" + FakeTelegram.TOKEN + "\"}");
        send("POST", "/channels/" + id + "/activate", "{}");
        await().atMost(Duration.ofSeconds(5)).until(() -> status(id).equals("connected"));
        assertThat(Files.readString(key)).isNotEqualTo(lost);
    }
}
