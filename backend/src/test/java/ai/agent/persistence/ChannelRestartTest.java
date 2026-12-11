package ai.agent.persistence;

import ai.agent.AgentServerApplication;
import ai.agent.channels.ChannelMessage;
import ai.agent.channels.ChannelStore;
import ai.agent.memory.ConversationStore;
import ai.agent.runs.Run;
import ai.agent.runs.RunStatus;
import ai.agent.runs.RunStore;
import ai.agent.support.DefaultApiKeyMockMvc;
import ai.agent.support.FakeOpenAiAudio;
import ai.agent.support.FakeTelegram;
import ai.agent.support.PostgresTestDatabase;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** A channel over PostgreSQL, with the server stopped at each point of a message. */
@Testcontainers(disabledWithoutDocker = true)
class ChannelRestartTest {

    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    @TempDir
    Path dataDir;

    private final FakeTelegram telegram = new FakeTelegram();
    private final FakeOpenAiAudio audio = new FakeOpenAiAudio();
    private final HttpClient http = HttpClient.newHttpClient();
    private ConfigurableApplicationContext app;
    private String channelId;

    private void start(String key) {
        app = new SpringApplicationBuilder(AgentServerApplication.class).run("--server.port=0", "--agent.store.type=postgres",
                "--agent.store.database-url=" + PostgresTestDatabase.url(), "--agent.data-dir=" + dataDir,
                "--agent.telegram.api-url=" + telegram.url(), "--agent.secrets-key=" + key, "--agent.channels.run-poll=20ms",
                "--agent.llm.providers.openai.api-key=" + FakeOpenAiAudio.KEY, "--agent.llm.providers.openai.base-url=" + audio.url(),
                "--agent.llm.providers.openai.discover=false", "--agent.llm.max-retries=0");
    }

    private String send(String method, String path, String json) throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(
                        URI.create("http://localhost:" + app.getEnvironment().getProperty("local.server.port") + path))
                .header("Authorization", "Bearer " + DefaultApiKeyMockMvc.TEST_API_KEY).header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return response.body();
    }

    @BeforeEach
    void channel() throws Exception {
        PostgresTestDatabase.fresh();
        start(KEY);
        String assistant = JsonPath.read(send("POST", "/v1/assistants", "{\"model\":\"stub:stub-model\"}"), "$.id");
        channelId = JsonPath.read(send("POST", "/channels", "{\"name\":\"Canal\",\"bot_token\":\"" + FakeTelegram.TOKEN
                + "\",\"assistant_id\":\"" + assistant + "\",\"failure_text\":\"falha\"}"), "$.id");
        send("POST", "/channels/" + channelId + "/activate", "{}");
        telegram.text("7", "oi");
        awaitNewest(ChannelMessage.Output.SENT);
    }

    @AfterEach
    void stop() {
        app.close();
        telegram.close();
        audio.close();
    }

    private ChannelStore store() {
        return app.getBean(ChannelStore.class);
    }

    private ChannelMessage newest() {
        return store().messages(channelId, 1, null).data().getFirst();
    }

    private void awaitNewest(ChannelMessage.Output output) {
        await().atMost(Duration.ofSeconds(8)).until(() -> !store().messages(channelId, 1, null).data().isEmpty() && newest().output() == output);
    }

    private List<String> sent() {
        return telegram.sent.stream().map(FakeTelegram.Sent::text).toList();
    }

    /** Puts the only message back to how a process stopped halfway would leave it, with the server down meanwhile. */
    private void restartWith(java.util.function.UnaryOperator<ChannelMessage> change) {
        store().update(newest().id(), m -> change.apply(m).withFinishedAt(null));
        telegram.sent.clear();
        app.close();
        start(KEY);
    }

    @Test
    void queuedMessageIsAnsweredInTheSameThread() {
        String thread = newest().threadId();
        restartWith(m -> m.withInbound(ChannelMessage.Inbound.QUEUED).withThreadId(null).withUserMessageId(null).withAttempt(2)
                .withRunId(null).withRunStatus(null).withOutput(ChannelMessage.Output.PENDING).withPartsSent(0));

        awaitNewest(ChannelMessage.Output.SENT);
        assertThat(newest().threadId()).isEqualTo(thread);
        assertThat(sent()).containsExactly("stub joke");
        telegram.text("7", "continua?");
        await().atMost(Duration.ofSeconds(8)).until(() -> sent().size() == 2);
    }

    @Test
    void interruptedRunSendsANoticeAndCanRunAgain() throws Exception {
        CountDownLatch never = new CountDownLatch(1);
        app.getBean(StubChatModel.class).enqueueBlockingText(never, "nunca");
        telegram.text("7", "demorada");
        await().atMost(Duration.ofSeconds(8)).until(() -> newest().text().equals("demorada") && newest().runId() != null);
        String runId = newest().runId();
        // As a killed process leaves it: an orderly shutdown may have time to end the run
        Run running = app.getBean(RunStore.class).find(runId).orElseThrow().withStatus(RunStatus.IN_PROGRESS);
        ChannelMessage waiting = newest();
        telegram.sent.clear();
        app.close();
        new PostgresRunStore(PostgresTestDatabase.shared(), java.time.Clock.systemUTC()).save(running);
        new PostgresChannelStore(PostgresTestDatabase.shared()).update(waiting.id(), m -> waiting);
        telegram.sent.clear();
        start(KEY);

        awaitNewest(ChannelMessage.Output.NOTICE_SENT);
        assertThat(newest().runStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(sent()).containsExactly("falha");
        send("POST", "/channels/" + channelId + "/messages/" + newest().id() + "/retry", "");
        awaitNewest(ChannelMessage.Output.SENT);
    }

    @Test
    void interruptedDeliveryIsNotRepeated() throws Exception {
        restartWith(m -> m.withOutput(ChannelMessage.Output.SENDING).withPartsSent(0));

        awaitNewest(ChannelMessage.Output.FAILED);
        assertThat(newest().outputError()).contains("restarted");
        assertThat(sent()).isEmpty();
        send("POST", "/channels/" + channelId + "/messages/" + newest().id() + "/retry", "");
        awaitNewest(ChannelMessage.Output.SENT);
        assertThat(sent()).containsExactly("stub joke");
    }

    @Test
    void runCreatedJustBeforeTheStopIsFoundNotRepeated() {
        String runId = newest().runId();
        String thread = newest().threadId();
        restartWith(m -> m.withRunId(null).withRunStatus(null).withOutput(ChannelMessage.Output.PENDING).withPartsSent(0));

        awaitNewest(ChannelMessage.Output.SENT);
        assertThat(newest().runId()).isEqualTo(runId);
        assertThat(app.getBean(RunStore.class).forThread(thread)).hasSize(1);
        assertThat(app.getBean(ConversationStore.class).messages(thread)).hasSize(2);
        assertThat(sent()).containsExactly("stub joke");
    }

    @Test
    void anAudioBeingReadIsReadAgain() throws Exception {
        send("POST", "/channels/" + channelId, "{\"transcription_model\":\"openai:whisper-1\"}");
        telegram.files.put("v1", "som".getBytes());
        audio.release = new CountDownLatch(1);
        telegram.media("7", "\"voice\":{\"file_id\":\"v1\",\"duration\":4}");
        await().atMost(Duration.ofSeconds(8)).until(() -> audio.count("transcriptions") == 1);
        telegram.sent.clear();
        app.close();
        assertThat(sent()).isEmpty();
        audio.release = null;
        start(KEY);

        awaitNewest(ChannelMessage.Output.SENT);
        assertThat(newest().text()).isEqualTo("que horas fecha?");
        assertThat(audio.count("transcriptions")).isEqualTo(2);
        assertThat(sent()).containsExactly("stub joke");
    }

    @Test
    void anInterruptedVoiceDoesNotRepeatTheText() {
        restartWith(m -> m.withAudio(ChannelMessage.Audio.PENDING));

        await().atMost(Duration.ofSeconds(8)).until(() -> newest().finished());
        assertThat(newest().output()).isEqualTo(ChannelMessage.Output.SENT);
        assertThat(newest().audio()).isEqualTo(ChannelMessage.Audio.FAILED);
        assertThat(sent()).isEmpty();
        assertThat(telegram.uploads).isEmpty();
    }

    @Test
    void aChannelAndAMessageSavedBeforeMediaExisted() throws Exception {
        String message = newest().id();
        var jdbc = PostgresTestDatabase.shared().jdbc();
        jdbc.sql("UPDATE channels SET body = (body::jsonb - 'media')::json").update();
        jdbc.sql("UPDATE channel_messages SET body = (body::jsonb - 'media' - 'mediaRead' - 'audio' - 'audioError')::json").update();

        assertThat(JsonPath.<String>read(send("GET", "/channels/" + channelId, ""), "$.audio_reply")).isEqualTo("never");
        assertThat(store().message(message).orElseThrow().mediaRead()).isFalse();
        telegram.sent.clear();
        telegram.text("7", "continua?");
        await().atMost(Duration.ofSeconds(8)).until(() -> sent().size() == 1);
    }

    @Test
    void aLostKeyLeavesTheChannelInErrorUntilTheTokenIsSetAgain() throws Exception {
        app.close();
        start("");

        String channel = send("GET", "/channels/" + channelId, "");
        assertThat(JsonPath.<String>read(channel, "$.connection.status")).isEqualTo("error");
        assertThat(JsonPath.<String>read(channel, "$.connection.error")).contains("missing", "AGENT_SECRETS_KEY", "token");
        assertThat(dataDir.resolve("secrets.key")).doesNotExist();

        send("POST", "/channels/" + channelId + "/deactivate", "{}");
        send("POST", "/channels/" + channelId, "{\"bot_token\":\"" + FakeTelegram.TOKEN + "\"}");
        send("POST", "/channels/" + channelId + "/activate", "{}");
        await().atMost(Duration.ofSeconds(5)).until(() ->
                JsonPath.<String>read(send("GET", "/channels/" + channelId, ""), "$.connection.status").equals("connected"));
        assertThat(dataDir.resolve("secrets.key")).exists();
        telegram.sent.clear();
        telegram.text("7", "voltou?");
        await().atMost(Duration.ofSeconds(8)).until(() -> sent().size() == 1);
    }

    @Test
    void anotherSecretsKeyLeavesTheChannelInError() throws Exception {
        app.close();
        start("BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBA=");

        String channel = send("GET", "/channels/" + channelId, "");
        assertThat(JsonPath.<String>read(channel, "$.connection.status")).isEqualTo("error");
        assertThat(JsonPath.<String>read(channel, "$.connection.error")).contains("AGENT_SECRETS_KEY").contains("token");
    }
}
