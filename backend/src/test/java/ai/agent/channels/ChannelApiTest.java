package ai.agent.channels;

import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.runs.RunStore;
import ai.agent.support.FakeTelegram;
import ai.agent.support.StubChatModel;
import ai.agent.support.StubStreamingChatModel;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.FinishReason;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.exception.RateLimitException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static ai.agent.support.FakeTelegram.TOKEN;
import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole channel over a fake Telegram: configuration, receiving, running, answering, cancelling and trying again. */
@SpringBootTest(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.channels.run-poll=20ms",
        "agent.channels.first-backoff=50ms"})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ChannelApiTest {

    private static final FakeTelegram telegram = new FakeTelegram();
    private static final String ORDER_TOOL = "{\"type\":\"function\",\"function\":{\"name\":\"get_order_status\",\"description\":\"Order status\","
            + "\"parameters\":{\"type\":\"object\",\"properties\":{\"order_id\":{\"type\":\"string\"}}}}}";

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.telegram.api-url", telegram::url);
        registry.add("agent.data-dir", dataDir::toString);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private StubStreamingChatModel streaming;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private RunStore runs;
    @Autowired
    private ChannelStore store;

    private String assistantId;

    @BeforeEach
    void setUp() throws Exception {
        telegram.reset();
        model.reset();
        assistantId = read(postJson("/v1/assistants", "{\"model\":\"stub:stub-model\",\"tools\":[" + ORDER_TOOL + "]}"), "$.id");
    }

    @AfterEach
    void removeChannels() throws Exception {
        for (Channel channel : store.channels()) {
            mvc.perform(delete("/channels/{id}", channel.id())).andExpect(status().isOk());
        }
    }

    @AfterAll
    static void close() {
        telegram.close();
    }

    private ResultActions postJson(String path, String json, Object... vars) throws Exception {
        return mvc.perform(post(path, vars).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private <T> T read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), path);
    }

    private ResultActions createChannel(String extra) throws Exception {
        return postJson("/channels", "{\"name\":\"Atendimento\",\"bot_token\":\"" + TOKEN + "\",\"assistant_id\":\"" + assistantId + "\""
                + ",\"failure_text\":\"falha\",\"refusal_text\":\"recusa\"" + extra + "}");
    }

    private String channel(String extra) throws Exception {
        return read(createChannel(extra).andExpect(status().isOk()), "$.id");
    }

    private String connected(String extra) throws Exception {
        String id = channel(extra);
        postJson("/channels/{id}/activate", "{}", id).andExpect(status().isOk());
        awaitConnection(id, "connected");
        return id;
    }

    private void awaitConnection(String id, String expected) {
        await().atMost(Duration.ofSeconds(5)).until(() -> read(mvc.perform(get("/channels/{id}", id)), "$.connection.status").equals(expected));
    }

    /** "message/run/output" of the {@code index}-th newest message, as the list shows it. */
    private String steps(String channelId, int index) throws Exception {
        String json = mvc.perform(get("/channels/{id}/messages", channelId)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        if (JsonPath.<List<?>>read(json, "$.data").size() <= index) {
            return "";
        }
        String item = "$.data[" + index + "]";
        return JsonPath.read(json, item + ".message.status") + "/" + JsonPath.read(json, item + ".run.status") + "/"
                + JsonPath.read(json, item + ".output.status");
    }

    private void awaitSteps(String channelId, int index, String expected) {
        await().atMost(Duration.ofSeconds(8)).pollInterval(Duration.ofMillis(20))
                .untilAsserted(() -> assertThat(steps(channelId, index)).isEqualTo(expected));
    }

    private <T> T newest(String channelId, String field) throws Exception {
        return read(mvc.perform(get("/channels/{id}/messages", channelId)), "$.data[0]." + field);
    }

    private ResultActions act(String channelId, String messageId, String action) throws Exception {
        return postJson("/channels/{c}/messages/{m}/" + action, "", channelId, messageId);
    }

    private List<String> sentTo(String contact) {
        return telegram.sent.stream().filter(s -> s.chatId().equals(contact)).map(FakeTelegram.Sent::text).toList();
    }

    private List<String> userTexts(String threadId) {
        return conversations.messages(threadId).stream().filter(m -> m.role() == StoredMessage.Role.USER).map(StoredMessage::content).toList();
    }

    // --- Configuration ---

    @Test
    void createdInactiveWithoutShowingTheToken(CapturedOutput output) throws Exception {
        ResultActions created = createChannel(",\"required_group_id\":\"-1001\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(matchesPattern("chn_[A-Za-z0-9]{24}")))
                .andExpect(jsonPath("$.bot.username").value("teste_bot"))
                .andExpect(jsonPath("$.bot_token_set").value(true))
                .andExpect(jsonPath("$.required_group_id").value("-1001"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.connection.status").value("inactive"));
        String body = created.andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(TOKEN).doesNotContain("encrypted");
        assertThat(Files.readString(dataDir.resolve("channels.json"))).doesNotContain(TOKEN);
        assertThat(output.getAll()).doesNotContain(TOKEN);
    }

    @Test
    void invalidChannelsAreNotStored() throws Exception {
        postJson("/channels", "{\"name\":\"x\",\"bot_token\":\"1:errado\",\"assistant_id\":\"" + assistantId + "\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value(containsString("bot_token")));
        postJson("/channels", "{\"name\":\"x\",\"bot_token\":\"" + TOKEN + "\",\"assistant_id\":\"asst_none\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value(containsString("assistant_id")));
        createChannel(",\"required_group_id\":\"meu grupo\"").andExpect(status().isBadRequest());
        postJson("/channels", "{\"name\":\"x\",\"assistant_id\":\"" + assistantId + "\"}").andExpect(status().isBadRequest());
        assertThat(store.channels()).isEmpty();

        channel("");
        createChannel("").andExpect(status().isConflict());
        assertThat(store.channels()).hasSize(1);
    }

    @Test
    void partialUpdateAndTokenOnlyWhenInactive() throws Exception {
        String id = connected("");
        postJson("/channels/{id}", "{\"name\":\"Novo\",\"bot_token\":\"\",\"required_group_id\":\"@grupo\"}", id).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Novo")).andExpect(jsonPath("$.failure_text").value("falha"))
                .andExpect(jsonPath("$.required_group_id").value("@grupo"));
        postJson("/channels/{id}", "{\"required_group_id\":null}", id).andExpect(jsonPath("$.required_group_id").isEmpty());

        String before = store.channel(id).orElseThrow().encryptedToken();
        postJson("/channels/{id}", "{\"bot_token\":\"" + TOKEN + "\"}", id).andExpect(status().isConflict());
        assertThat(store.channel(id).orElseThrow().encryptedToken()).isEqualTo(before);
        postJson("/channels/{id}/deactivate", "", id).andExpect(jsonPath("$.connection.status").value("inactive"));
        postJson("/channels/{id}", "{\"bot_token\":\"" + TOKEN + "\"}", id).andExpect(status().isOk());
    }

    @Test
    void aWebhookIsOnlyReplacedWhenAsked() throws Exception {
        String id = channel("");
        telegram.webhook = "https://example.com/hook";
        telegram.text("7", "pendente");

        postJson("/channels/{id}/activate", "{}", id).andExpect(status().isConflict());
        assertThat(telegram.webhook).isNotEmpty();
        assertThat(store.channel(id).orElseThrow().active()).isFalse();

        postJson("/channels/{id}/activate", "{\"replace_webhook\":true}", id).andExpect(status().isOk());
        assertThat(telegram.webhook).isEmpty();
        awaitSteps(id, 0, "accepted/completed/sent");
    }

    @Test
    void connectionRecoversFromFailuresAndStopsOnARevokedToken() throws Exception {
        String id = connected("");
        telegram.failAlways("getUpdates", 409, "Conflict: terminated by other getUpdates request");
        awaitConnection(id, "error");
        mvc.perform(get("/channels/{id}", id)).andExpect(jsonPath("$.connection.error").value(containsString("Conflict")));
        telegram.recover("getUpdates");
        awaitConnection(id, "connected");

        telegram.token = "4242:outro";
        awaitConnection(id, "error");
        long calls = telegram.count("getUpdates");
        Thread.sleep(300);
        assertThat(telegram.count("getUpdates")).isEqualTo(calls);
    }

    @Test
    void deletingAChannelStopsTheBotAndKeepsTheThread() throws Exception {
        String id = connected("");
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/completed/sent");
        String thread = newest(id, "thread_id");

        mvc.perform(delete("/channels/{id}", id)).andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(true));

        mvc.perform(get("/channels/{id}/messages", id)).andExpect(status().isNotFound());
        assertThat(conversations.exists(thread)).isTrue();
        telegram.text("7", "tem alguém?");
        Thread.sleep(300);
        assertThat(sentTo("7")).containsExactly("stub joke");
    }

    // --- Receiving and running ---

    @Test
    void answersInTheContactsThreadWithTheHistory() throws Exception {
        String id = connected("");
        // The model holds the answer, so the run is still going when the typing action is due
        CountDownLatch answer = new CountDownLatch(1);
        model.enqueueBlockingText(answer, "Olá, Ana!");
        telegram.text("7", "oi");
        await().atMost(Duration.ofSeconds(5)).until(() -> telegram.count("sendChatAction") > 0);
        answer.countDown();
        awaitSteps(id, 0, "accepted/completed/sent");
        String thread = newest(id, "thread_id");
        assertThat(this.<String>newest(id, "contact.name")).isEqualTo("Ana Lima");
        assertThat(this.<Boolean>newest(id, "can_cancel")).isFalse();
        assertThat(this.<Boolean>newest(id, "can_retry")).isFalse();

        model.enqueueText("Às 18h.");
        telegram.text("7", "que horas fecha?");
        awaitSteps(id, 1, "accepted/completed/sent");
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(this.<String>newest(id, "thread_id")).isEqualTo(thread);
        assertThat(sentTo("7")).containsExactly("Olá, Ana!", "Às 18h.");
        assertThat(model.lastRequest().messages()).hasSize(3);
        mvc.perform(get("/threads/{id}/history", thread)).andExpect(jsonPath("$.length()").value(4));

        conversations.delete(thread);
        assertThat(steps(id, 0)).isEmpty();
        telegram.text("7", "de novo");
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(this.<String>newest(id, "thread_id")).isNotEqualTo(thread);
    }

    @Test
    void anotherAssistantStartsANewThreadAndKeepsTheOldOne() throws Exception {
        String id = connected("");
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/completed/sent");
        String thread = newest(id, "thread_id");
        String other = read(postJson("/v1/assistants", "{\"model\":\"stub:stub-model\"}"), "$.id");
        postJson("/channels/{id}", "{\"assistant_id\":\"" + other + "\"}", id).andExpect(status().isOk());

        telegram.text("7", "e agora?");
        awaitSteps(id, 1, "accepted/completed/sent");
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(this.<String>newest(id, "thread_id")).isNotEqualTo(thread);
        assertThat(model.lastRequest().messages()).hasSize(1);
        assertThat(conversations.messages(thread)).hasSize(2);
        assertThat(runs.find(newest(id, "run.id")).orElseThrow().assistantId()).isEqualTo(other);

        // Any other change keeps the conversation
        String second = newest(id, "thread_id");
        postJson("/channels/{id}", "{\"name\":\"Outro\",\"assistant_id\":\"" + other + "\"}", id).andExpect(status().isOk());
        telegram.text("7", "continua?");
        awaitSteps(id, 2, "accepted/completed/sent");
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(this.<String>newest(id, "thread_id")).isEqualTo(second);
    }

    @Test
    void typingCanBeTurnedOff() throws Exception {
        String id = connected(",\"typing\":false");
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(telegram.count("sendChatAction")).isZero();

        postJson("/channels/{id}", "{\"typing\":\"sim\"}", id).andExpect(status().isBadRequest());
        postJson("/channels/{id}", "{\"typing\":true}", id).andExpect(jsonPath("$.typing").value(true));
        CountDownLatch answer = new CountDownLatch(1);
        model.enqueueBlockingText(answer, "stub joke");
        telegram.text("7", "de novo");
        await().atMost(Duration.ofSeconds(5)).until(() -> telegram.count("sendChatAction") > 0);
        answer.countDown();
        awaitSteps(id, 1, "accepted/completed/sent");
        awaitSteps(id, 0, "accepted/completed/sent");
    }

    @Test
    void theHintShowsOnlyTheEndsOfTheToken() throws Exception {
        String token = telegram.token;
        telegram.token = "123456789:AAabcdefghijklmnopqrstuvwxyz0123WXYZ";
        try {
            postJson("/channels", "{\"name\":\"x\",\"bot_token\":\"" + telegram.token + "\",\"assistant_id\":\"" + assistantId + "\"}")
                    .andExpect(status().isOk()).andExpect(jsonPath("$.bot_token_hint").value("123456…WXYZ"))
                    .andExpect(jsonPath("$.typing").value(true));
        } finally {
            telegram.token = token;
        }
    }

    @Test
    void repeatedUpdatesAndGroupsAreIgnored() throws Exception {
        String id = connected("");
        long update = telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/completed/sent");
        telegram.redeliver(update, "{\"chat\":{\"id\":7,\"type\":\"private\"},\"from\":{\"id\":7,\"first_name\":\"Ana\"},\"text\":\"oi\"}");
        telegram.update("{\"chat\":{\"id\":-5,\"type\":\"supergroup\"},\"from\":{\"id\":7,\"first_name\":\"Ana\"},\"text\":\"oi\"}");

        await().atMost(Duration.ofSeconds(5)).until(() -> telegram.pendingUpdates() == 0);
        mvc.perform(get("/channels/{id}/messages", id)).andExpect(jsonPath("$.data.length()").value(1));
        assertThat(sentTo("7")).hasSize(1);
    }

    @Test
    void requiredGroup() throws Exception {
        String id = connected(",\"required_group_id\":\"-1001\"");
        telegram.members.put("1", "\"member\"");
        telegram.text("1", "oi");
        awaitSteps(id, 0, "accepted/completed/sent");

        int threads = conversations.ids().size();
        int calls = model.calls();
        telegram.text("2", "oi");
        awaitSteps(id, 0, "rejected/null/notice_sent");
        assertThat(sentTo("2")).containsExactly("recusa");

        telegram.failNext("getChatMember", 400, "Bad Request: chat not found", null);
        telegram.text("3", "oi");
        awaitSteps(id, 0, "failed/null/notice_sent");
        assertThat(sentTo("3")).containsExactly("falha");
        assertThat(this.<String>newest(id, "message.error")).contains("chat not found");
        assertThat(conversations.ids()).hasSize(threads);
        assertThat(model.calls()).isEqualTo(calls);
    }

    @Test
    void oneMessageAtATimePerContactAndContactsInParallel() throws Exception {
        String id = connected("");
        CountDownLatch release = new CountDownLatch(1);
        model.enqueueBlockingText(release, "primeira");
        telegram.text("7", "um");
        awaitSteps(id, 0, "accepted/in_progress/pending");
        model.enqueueText("outra pessoa");
        telegram.text("7", "dois");
        telegram.text("8", "oi");
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(sentTo("8")).containsExactly("outra pessoa");
        assertThat(steps(id, 1)).isEqualTo("queued/null/pending");

        model.enqueueText("segunda");
        release.countDown();
        awaitSteps(id, 1, "accepted/completed/sent");
        assertThat(sentTo("7")).containsExactly("primeira", "segunda");
    }

    @Test
    void waitsForARunOfAnotherClientOnTheSameThread() throws Exception {
        String id = connected("");
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/completed/sent");
        String thread = newest(id, "thread_id");
        CountDownLatch release = new CountDownLatch(1);
        model.enqueueBlockingText(release, "pelo v1");
        postJson("/v1/threads/{t}/runs", "{\"assistant_id\":\"" + assistantId + "\"}", thread).andExpect(status().isOk());
        await().until(() -> model.calls() == 2);

        telegram.text("7", "e agora?");
        awaitSteps(id, 0, "accepted/null/pending");
        model.enqueueText("agora sim");
        release.countDown();
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(sentTo("7")).containsExactly("stub joke", "agora sim");
    }

    @Test
    void clientToolIsAnsweredByHand() throws Exception {
        String id = connected("");
        model.enqueueToolCalls(call("call_1", "get_order_status", "{\"order_id\":\"A\"}"));
        telegram.text("7", "meu pedido?");
        awaitSteps(id, 0, "accepted/requires_action/pending");
        assertThat(this.<String>newest(id, "run.tool_calls[0].name")).isEqualTo("get_order_status");
        assertThat(this.<String>newest(id, "run.tool_calls[0].arguments")).contains("order_id");

        model.enqueueText("Foi enviado.");
        postJson("/v1/threads/{t}/runs/{r}/submit_tool_outputs", "{\"tool_outputs\":[{\"tool_call_id\":\"call_1\",\"output\":\"shipped\"}]}",
                newest(id, "thread_id"), newest(id, "run.id")).andExpect(status().isOk());
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(sentTo("7")).containsExactly("Foi enviado.");
    }

    // --- Output ---

    @Test
    void longAnswerArrivesWholeEvenWhenTelegramAsksToWait() throws Exception {
        String id = connected("");
        String answer = "a".repeat(4095) + "😀" + "b".repeat(4904);
        model.enqueueText(answer);
        telegram.failNext("sendMessage", 429, "Too Many Requests: retry after 1", 1);
        telegram.text("7", "conte tudo");
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(sentTo("7")).hasSize(3).allSatisfy(p -> assertThat(p).hasSizeLessThanOrEqualTo(4096));
        assertThat(String.join("", sentTo("7"))).isEqualTo(answer);
    }

    @Test
    void formattingGoesToTelegramAndARefusedOneBecomesPlainText() throws Exception {
        String id = connected("");
        model.enqueueText("Pedido **A-1001** enviado");
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/completed/sent");
        var body = telegram.calls.stream().filter(c -> c.method().equals("sendMessage")).findFirst().orElseThrow().body();
        assertThat(body.path("entities").toString()).isEqualTo("[{\"type\":\"bold\",\"offset\":7,\"length\":6}]");

        model.enqueueText("Pedido **B-2** enviado");
        telegram.failNext("sendMessage", 400, "Bad Request: can't parse entities", null);
        telegram.text("7", "e o outro?");
        awaitSteps(id, 1, "accepted/completed/sent");
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(sentTo("7")).containsExactly("Pedido A-1001 enviado", "Pedido B-2 enviado");
        assertThat(telegram.calls.stream().filter(c -> c.method().equals("sendMessage")).toList().getLast().body().has("entities")).isFalse();
    }

    @Test
    void failedRunSendsANoticeWithoutDetailsAndCanRunAgain() throws Exception {
        String id = connected("");
        model.enqueueFailure(new RateLimitException("slow down"));
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/failed/notice_sent");
        assertThat(sentTo("7")).containsExactly("falha");
        assertThat(this.<String>newest(id, "run.error")).isNotBlank();
        assertThat(this.<Boolean>newest(id, "can_retry")).isTrue();
        String thread = newest(id, "thread_id");
        String firstRun = newest(id, "run.id");

        model.enqueueText("agora foi");
        act(id, newest(id, "id"), "retry").andExpect(status().isOk());
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(sentTo("7")).containsExactly("falha", "agora foi");
        assertThat(userTexts(thread)).containsExactly("oi");
        assertThat(this.<String>newest(id, "run.id")).isNotEqualTo(firstRun);
        assertThat(runs.forThread(thread)).hasSize(2);
        act(id, newest(id, "id"), "retry").andExpect(status().isConflict());
    }

    @Test
    void onlyTheLastMessageRunsAgain() throws Exception {
        String id = connected("");
        model.enqueueFailure(new RateLimitException("slow down"));
        telegram.text("7", "um");
        awaitSteps(id, 0, "accepted/failed/notice_sent");
        String first = newest(id, "id");
        String thread = newest(id, "thread_id");
        telegram.text("7", "dois");
        awaitSteps(id, 1, "accepted/failed/notice_sent");
        awaitSteps(id, 0, "accepted/completed/sent");

        act(id, first, "retry").andExpect(status().isConflict());
        assertThat(runs.forThread(thread)).hasSize(2);
    }

    @Test
    void failedDeliveryIsSentAgainWithoutAnotherRun() throws Exception {
        String id = connected("");
        model.enqueueText("resposta");
        telegram.failNext("sendMessage", 403, "Forbidden: bot was blocked by the user", null);
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/completed/failed");
        assertThat(this.<String>newest(id, "output.error")).contains("blocked");
        assertThat(sentTo("7")).isEmpty();

        act(id, newest(id, "id"), "retry").andExpect(status().isOk());
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(sentTo("7")).containsExactly("resposta");
        assertThat(model.calls()).isEqualTo(1);
        assertThat(runs.forThread(newest(id, "thread_id"))).hasSize(1);
    }

    @Test
    void resumesFromTheFirstPartNotSent() throws Exception {
        String id = connected("");
        model.enqueueText("a".repeat(4096) + "fim");
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/completed/sent");
        store.update(newest(id, "id"), m -> m.withPartsSent(1).withOutput(ChannelMessage.Output.FAILED));
        telegram.sent.clear();

        act(id, newest(id, "id"), "retry").andExpect(status().isOk());
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(sentTo("7")).containsExactly("fim");
    }

    @Test
    void aDeliveryWithoutConfirmationIsNotRepeated() throws Exception {
        String id = connected("");
        telegram.dropNext("sendMessage");
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/completed/failed");
        assertThat(telegram.count("sendMessage")).isEqualTo(1);
    }

    @Test
    void deletedAssistantSendsANotice() throws Exception {
        String id = connected("");
        mvc.perform(delete("/v1/assistants/{id}", assistantId)).andExpect(status().isOk());
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/null/notice_sent");
        assertThat(sentTo("7")).containsExactly("falha");
        assertThat(this.<String>newest(id, "run.error")).contains("No assistant found");
    }

    @Test
    void theFailureTextIsSentUnlessTurnedOff() throws Exception {
        String id = connected("");
        mvc.perform(get("/channels/{id}", id)).andExpect(jsonPath("$.send_failure_text").value(true));
        postJson("/channels/{id}", "{\"send_failure_text\":\"no\"}", id).andExpect(status().isBadRequest());
        postJson("/channels/{id}", "{\"send_failure_text\":false}", id).andExpect(status().isOk())
                .andExpect(jsonPath("$.send_failure_text").value(false)).andExpect(jsonPath("$.failure_text").value("falha"));

        model.enqueueFailure(new RateLimitException("slow down"));
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/failed/notice_skipped");
        assertThat(sentTo("7")).isEmpty();
        assertThat(this.<String>newest(id, "run.error")).isNotBlank();
        assertThat(this.<Boolean>newest(id, "can_retry")).isTrue();

        model.enqueueText("agora foi");
        act(id, newest(id, "id"), "retry").andExpect(status().isOk());
        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(sentTo("7")).containsExactly("agora foi");
    }

    @Test
    void theRefusalTextIsSentEvenWithTheFailureTextOff() throws Exception {
        String id = connected(",\"required_group_id\":\"-1001\",\"send_failure_text\":false");
        telegram.text("7", "oi");
        awaitSteps(id, 0, "rejected/null/notice_sent");
        assertThat(sentTo("7")).containsExactly("recusa");
    }

    @Test
    void anAnswerCutByTheTokenLimitIsDelivered() throws Exception {
        String id = connected("");
        model.enqueue(ChatResponse.builder().aiMessage(AiMessage.from("Um texto que")).modelName("stub-model")
                .finishReason(FinishReason.LENGTH).build());
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/incomplete/sent");
        assertThat(sentTo("7")).containsExactly("Um texto que");
        assertThat(this.<String>newest(id, "run.error")).isEqualTo("max_completion_tokens");
    }

    @Test
    void aStoppedAnswerNeverReachesTheContact() throws Exception {
        String id = connected("");
        model.enqueueText("bla ".repeat(1000));
        streaming.delayBetweenPieces(20);
        telegram.text("7", "oi");
        awaitSteps(id, 0, "accepted/in_progress/pending");
        String thread = newest(id, "thread_id");
        await().pollDelay(Duration.ofMillis(300)).until(() -> streaming.streams() == 1);

        act(id, newest(id, "id"), "cancel").andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(2)).until(() -> steps(id, 0).equals("accepted/cancelled/notice_sent"));
        assertThat(sentTo("7")).containsExactly("falha");
        assertThat(conversations.messages(thread).getLast().interrupted()).isTrue();
    }

    // --- Cancelling ---

    @Test
    void cancelDiscardsTheAnswerAndTheQueueGoesOn() throws Exception {
        String id = connected("");
        CountDownLatch release = new CountDownLatch(1);
        model.enqueueBlockingText(release, "tarde demais");
        telegram.text("7", "um");
        awaitSteps(id, 0, "accepted/in_progress/pending");
        String first = newest(id, "id");
        telegram.text("7", "dois");
        awaitSteps(id, 0, "queued/null/pending");
        String second = newest(id, "id");
        telegram.text("7", "três");
        awaitSteps(id, 1, "queued/null/pending");

        act(id, second, "cancel").andExpect(status().isOk()).andExpect(jsonPath("$.message.status").value("cancelled"));
        act(id, first, "cancel").andExpect(status().isOk()).andExpect(jsonPath("$.can_cancel").value(false));
        model.enqueueText("resposta três");
        release.countDown();

        awaitSteps(id, 0, "accepted/completed/sent");
        assertThat(steps(id, 1)).isEqualTo("cancelled/null/notice_sent");
        assertThat(steps(id, 2)).isEqualTo("accepted/cancelled/notice_sent");
        assertThat(sentTo("7")).containsExactly("falha", "falha", "resposta três");
        assertThat(userTexts(newest(id, "thread_id"))).containsExactly("um", "três");
        act(id, newest(id, "id"), "cancel").andExpect(status().isConflict());
    }

    @Test
    void listIsPagedAndUnknownIdsAre404() throws Exception {
        String id = connected("");
        for (String text : List.of("um", "dois", "três")) {
            telegram.text("7", text);
        }
        awaitSteps(id, 2, "accepted/completed/sent");
        awaitSteps(id, 0, "accepted/completed/sent");
        ResultActions page = mvc.perform(get("/channels/{id}/messages", id).param("limit", "2"))
                .andExpect(jsonPath("$.has_more").value(true)).andExpect(jsonPath("$.data[0].text").value("três"));
        mvc.perform(get("/channels/{id}/messages", id).param("after", this.<String>read(page, "$.last_id")))
                .andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].text").value("um"))
                .andExpect(jsonPath("$.has_more").value(false));
        mvc.perform(get("/channels/chn_none/messages")).andExpect(status().isNotFound());
        act(id, "chm_none", "cancel").andExpect(status().isNotFound());
        act(id, "chm_none", "retry").andExpect(status().isNotFound());
    }
}
