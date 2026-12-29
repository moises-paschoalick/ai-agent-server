package ai.agent.channels;

import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The web channel end to end: configuration, visitor, question, answer with options, history and the limits. */
@SpringBootTest(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.channels.run-poll=20ms"})
@AutoConfigureMockMvc
class WebChannelTest {

    /** A request of the chat page of the server, which every channel accepts. */
    private static final RequestPostProcessor CHAT_PAGE = request -> {
        request.addHeader("Host", "chat.example");
        request.addHeader("Origin", "https://chat.example");
        return request;
    };
    private static final String VISITOR = WebChatController.VISITOR_HEADER;

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.data-dir", dataDir::toString);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ChannelStore store;

    private String assistantId;

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        assistantId = read(postJson("/v1/assistants", "{\"model\":\"stub:stub-model\"}"), "$.id");
    }

    @AfterEach
    void removeChannels() throws Exception {
        for (Channel channel : store.channels()) {
            mvc.perform(delete("/channels/{id}", channel.id())).andExpect(status().isOk());
        }
    }

    private ResultActions postJson(String path, String json, Object... vars) throws Exception {
        return mvc.perform(post(path, vars).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private <T> T read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), path);
    }

    private String webChannel(String extra) throws Exception {
        return read(postJson("/channels", "{\"type\":\"web\",\"name\":\"Dúvidas\",\"assistant_id\":\"" + assistantId + "\""
                + ",\"failure_text\":\"falha\"" + extra + "}").andExpect(status().isOk()), "$.id");
    }

    private String activeWebChannel(String extra) throws Exception {
        String id = webChannel(extra);
        postJson("/channels/{id}/activate", "{}", id).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.connection.status").value("connected"));
        return id;
    }

    private String visitor(String channelId) throws Exception {
        return read(mvc.perform(post("/public/channels/{id}/visitors", channelId).with(CHAT_PAGE)).andExpect(status().isOk()), "$.token");
    }

    private ResultActions ask(String channelId, String token, String text) throws Exception {
        return mvc.perform(post("/public/channels/{id}/messages", channelId).with(CHAT_PAGE).header(VISITOR, token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"" + text + "\"}"));
    }

    private String awaitStatus(String channelId, String token, String messageId, String expected) {
        String[] body = new String[1];
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            body[0] = mvc.perform(get("/public/channels/{id}/messages/{m}", channelId, messageId).with(CHAT_PAGE).header(VISITOR, token))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat((String) JsonPath.read(body[0], "$.status")).isEqualTo(expected);
        });
        return body[0];
    }

    @Test
    void createsWebChannelWithoutBot() throws Exception {
        postJson("/channels", "{\"type\":\"web\",\"name\":\"Dúvidas\",\"assistant_id\":\"" + assistantId + "\""
                + ",\"welcome_text\":\"Olá! Como posso ajudar?\",\"starter_prompts\":[\"Prazo de entrega\",\" \",\"Trocas\"],\"quick_replies\":true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("web"))
                .andExpect(jsonPath("$.bot").value(nullValue()))
                .andExpect(jsonPath("$.bot_token_set").value(false))
                .andExpect(jsonPath("$.starter_prompts.length()").value(2))
                .andExpect(jsonPath("$.quick_replies").value(true))
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void refusesTelegramFieldsAndTooManyPrompts() throws Exception {
        postJson("/channels", "{\"type\":\"web\",\"name\":\"x\",\"assistant_id\":\"" + assistantId + "\",\"bot_token\":\"123:abc\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message", containsString("bot_token")));
        postJson("/channels", "{\"type\":\"web\",\"name\":\"x\",\"assistant_id\":\"" + assistantId + "\",\"starter_prompts\":"
                + "[\"1\",\"2\",\"3\",\"4\",\"5\",\"6\",\"7\"]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message", containsString("starter_prompts")));
        postJson("/channels", "{\"type\":\"sms\",\"name\":\"x\",\"assistant_id\":\"" + assistantId + "\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message", containsString("type")));
        assertThat(store.channels()).isEmpty();
    }

    @Test
    void typeCannotChange() throws Exception {
        String id = webChannel("");
        postJson("/channels/{id}", "{\"type\":\"telegram\"}", id).andExpect(status().isBadRequest());
    }

    @Test
    void publicConfigurationHidesTheAssistant() throws Exception {
        String id = webChannel(",\"allowed_origins\":[\"https://loja.example\"],\"welcome_text\":\"Oi\",\"starter_prompts\":[\"Horários\"]");

        mvc.perform(get("/public/channels/{id}", id).header("Origin", "https://loja.example"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "*"))
                .andExpect(jsonPath("$.name").value("Dúvidas"))
                .andExpect(jsonPath("$.welcome_text").value("Oi"))
                .andExpect(jsonPath("$.starter_prompts[0]").value("Horários"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.assistant_id").doesNotExist());
        mvc.perform(get("/public/channels/{id}/chat", id))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-channel=\"" + id + "\"")));
        mvc.perform(get("/public/channels/chn_missing")).andExpect(status().isNotFound());
    }

    @Test
    void answersTheVisitorWithOptions() throws Exception {
        String id = activeWebChannel(",\"quick_replies\":true");
        String token = visitor(id);
        CountDownLatch release = new CountDownLatch(1);
        model.enqueueBlockingText(release, "Posso ajudar.\n```options\n- Rastrear pedido\n- Trocar produto\n```");

        String messageId = read(ask(id, token, "Oi").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("pending")), "$.id");
        // One message at a time per visitor
        ask(id, token, "Oi de novo").andExpect(status().isConflict());
        release.countDown();

        String done = awaitStatus(id, token, messageId, "answered");
        assertThat((String) JsonPath.read(done, "$.reply.text")).isEqualTo("Posso ajudar.");
        assertThat((List<String>) JsonPath.read(done, "$.reply.options")).containsExactly("Rastrear pedido", "Trocar produto");
        assertThat(model.lastRequest().messages().toString()).contains("```options");

        mvc.perform(get("/public/channels/{id}/messages", id).with(CHAT_PAGE).header(VISITOR, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].role").value("user"))
                .andExpect(jsonPath("$.data[1].options[1]").value("Trocar produto"))
                .andExpect(jsonPath("$.pending_message_id").value(nullValue()));
        // The operator sees it like any channel message
        mvc.perform(get("/channels/{id}/messages", id))
                .andExpect(jsonPath("$.data[0].output.status").value("sent"));
    }

    @Test
    void failedRunShowsTheFailureText() throws Exception {
        String id = activeWebChannel("");
        String token = visitor(id);
        model.enqueueFailure(new IllegalStateException("boom"));

        String messageId = read(ask(id, token, "Oi").andExpect(status().isOk()), "$.id");

        String done = awaitStatus(id, token, messageId, "failed");
        assertThat((String) JsonPath.read(done, "$.reply.text")).isEqualTo("falha");
    }

    @Test
    void withoutQuickRepliesNoExtraInstructions() throws Exception {
        String id = activeWebChannel("");
        String token = visitor(id);
        model.enqueueText("Às 18h.");

        String messageId = read(ask(id, token, "Que horas fecha?").andExpect(status().isOk()), "$.id");

        awaitStatus(id, token, messageId, "answered");
        assertThat(model.lastRequest().messages().toString()).doesNotContain("```options");
    }

    @Test
    void visitorTokenBelongsToOneChannel() throws Exception {
        String first = activeWebChannel("");
        String second = activeWebChannel("");
        String token = visitor(first);

        ask(second, token, "Oi").andExpect(status().isUnauthorized());
        ask(first, "forged", "Oi").andExpect(status().isUnauthorized());
        mvc.perform(get("/public/channels/{id}/messages", first).with(CHAT_PAGE)).andExpect(status().isUnauthorized());
    }

    @Test
    void inactiveChannelRefusesMessages() throws Exception {
        String id = webChannel("");
        String token = visitor(id);

        ask(id, token, "Oi").andExpect(status().isConflict());
        ask(id, token, " ").andExpect(status().isConflict()); // inactive is checked first
    }

    @Test
    void allowedSitesAndBrowsersOnly() throws Exception {
        String id = activeWebChannel(",\"allowed_origins\":[\"https://loja.example/\"],\"block_bots\":true");
        String chrome = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36";

        mvc.perform(get("/channels/{id}", id)).andExpect(jsonPath("$.allowed_origins[0]").value("https://loja.example"));
        mvc.perform(get("/public/channels/{id}", id).header("Origin", "https://loja.example").header("User-Agent", chrome))
                .andExpect(status().isOk());
        mvc.perform(get("/public/channels/{id}", id).header("Origin", "https://outro.example").header("User-Agent", chrome))
                .andExpect(status().isForbidden());
        mvc.perform(post("/public/channels/{id}/visitors", id).header("Origin", "https://loja.example").header("User-Agent", "curl/8.5.0"))
                .andExpect(status().isForbidden());
        postJson("/channels", "{\"type\":\"web\",\"name\":\"x\",\"assistant_id\":\"" + assistantId + "\",\"allowed_origins\":[\"loja.example\"]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message", containsString("is not an origin")));
    }

    @Test
    void rateLimitAnswers429WithRetryAfter() throws Exception {
        String id = activeWebChannel(",\"messages_per_hour_per_visitor\":1");
        String token = visitor(id);
        model.enqueueText("Às 18h.");
        String first = read(ask(id, token, "Que horas fecha?").andExpect(status().isOk()), "$.id");
        awaitStatus(id, token, first, "answered");

        ask(id, token, "E amanhã?")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.error.code").value("rate_limit_exceeded"));
        postJson("/channels/{id}", "{\"messages_per_hour_per_visitor\":0}", id).andExpect(status().isBadRequest());
    }

    @Test
    void aNewChannelRefusesOtherSites() throws Exception {
        String id = activeWebChannel("");

        mvc.perform(get("/public/channels/{id}", id).with(CHAT_PAGE)).andExpect(status().isOk());
        for (String path : List.of("/public/channels/{id}", "/public/channels/{id}/messages")) {
            mvc.perform(get(path, id).header("Origin", "https://loja.example")).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("web_chat_forbidden"));
        }
    }

    @Test
    void theAnswersRenewTheTokenOfTheSameVisitor() throws Exception {
        String id = activeWebChannel("");
        String token = visitor(id);
        model.enqueueText("Às 18h.");

        ResultActions sent = ask(id, token, "Que horas fecha?").andExpect(status().isOk());
        String renewed = sent.andReturn().getResponse().getHeader(VISITOR);
        assertThat(renewed).isNotBlank().isNotEqualTo(token);
        awaitStatus(id, renewed, read(sent, "$.id"), "answered");
        mvc.perform(get("/public/channels/{id}/messages", id).with(CHAT_PAGE).header(VISITOR, renewed))
                .andExpect(header().exists(VISITOR))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString(VISITOR)))
                .andExpect(jsonPath("$.data.length()").value(2));
        ask(id, "forged", "Oi").andExpect(status().isUnauthorized()).andExpect(header().doesNotExist(VISITOR));
    }

    @Test
    void telegramChannelsHaveNoWebChat() throws Exception {
        store.saveChannel(ChannelStoreContract.channel("chn_t", 1));
        mvc.perform(get("/public/channels/chn_t").with(CHAT_PAGE)).andExpect(status().isNotFound());
        mvc.perform(get("/public/channels/chn_t/chat")).andExpect(status().isNotFound());
    }
}
