package ai.agent.channels;

import ai.agent.channels.ChannelMessage.Inbound;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.support.FakeOpenAiAudio;
import ai.agent.support.FakeTelegram;
import ai.agent.support.Pdfs;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterAll;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import static ai.agent.support.FakeTelegram.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The contacts of a channel and the thread chosen for each one. */
@SpringBootTest(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.channels.run-poll=20ms",
        "agent.llm.providers.openai.api-key=" + FakeOpenAiAudio.KEY, "agent.llm.providers.openai.discover=false", "agent.llm.max-retries=0"})
@AutoConfigureMockMvc
class ChannelContactsTest {

    private static final FakeTelegram telegram = new FakeTelegram();
    private static final FakeOpenAiAudio audio = new FakeOpenAiAudio();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.telegram.api-url", telegram::url);
        registry.add("agent.llm.providers.openai.base-url", audio::url);
        registry.add("agent.data-dir", dataDir::toString);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @MockitoSpyBean
    private ConversationStore conversations;
    @Autowired
    private ChannelStore store;

    private String assistantId;
    private String channelId;

    @BeforeEach
    void connect() throws Exception {
        telegram.reset();
        telegram.files.put("v1", "som".getBytes());
        audio.reset();
        model.reset();
        assistantId = JsonPath.read(body(postJson("/v1/assistants", "{\"model\":\"stub:stub-model\"}")), "$.id");
        channelId = JsonPath.read(body(postJson("/channels", "{\"name\":\"Atendimento\",\"bot_token\":\"" + TOKEN + "\",\"assistant_id\":\""
                + assistantId + "\",\"transcription_model\":\"openai:whisper-1\"}").andExpect(status().isOk())), "$.id");
        postJson("/channels/{id}/activate", "{}", channelId).andExpect(status().isOk());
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
        audio.close();
    }

    private ResultActions postJson(String path, String json, Object... vars) throws Exception {
        return mvc.perform(post(path, vars).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private ResultActions choose(String contact, String threadId) throws Exception {
        return postJson("/channels/{c}/contacts/{id}", "{\"thread_id\":" + (threadId == null ? null : "\"" + threadId + "\"") + "}",
                channelId, contact);
    }

    /** Sends a text and waits for its answer; returns the thread. */
    private String talk(String contact, String text) {
        int before = store.messages(channelId, 100, null).data().size();
        telegram.text(contact, text);
        return awaitFinished(before + 1).threadId();
    }

    private ChannelMessage awaitFinished(int count) {
        await().atMost(Duration.ofSeconds(8)).pollInterval(Duration.ofMillis(20)).until(() -> {
            List<ChannelMessage> all = store.messages(channelId, 100, null).data();
            return all.size() == count && all.stream().allMatch(ChannelMessage::finished);
        });
        return store.messages(channelId, 1, null).data().getFirst();
    }

    private String threadOf(String contact) {
        return store.contact(channelId, contact).orElseThrow().threadId();
    }

    private List<String> userTexts(String threadId) {
        return conversations.messages(threadId).stream().filter(m -> m.role() == StoredMessage.Role.USER).map(StoredMessage::content).toList();
    }

    @Test
    void contactsAreListedByTheirLastMessage() throws Exception {
        mvc.perform(get("/channels/{id}/contacts", channelId)).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
        talk("7", "oi");
        String eight = talk("8", "oi");
        String seven = talk("7", "de novo");

        mvc.perform(get("/channels/{id}/contacts", channelId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(contains("7", "8")))
                .andExpect(jsonPath("$.data[*].thread_id").value(contains(seven, eight)))
                .andExpect(jsonPath("$.data[0].name").value("Ana Lima"));
        mvc.perform(get("/channels/{id}/contacts?limit=1&after=7", channelId))
                .andExpect(jsonPath("$.data[*].id").value(contains("8"))).andExpect(jsonPath("$.has_more").value(false));
        mvc.perform(get("/channels/chn_none/contacts")).andExpect(status().isNotFound());
        mvc.perform(get("/channels/{id}/contacts?after=99", channelId)).andExpect(status().isBadRequest());
    }

    @Test
    void aPdfSentInTheChatIsKnownToTheContactOfThatThread() throws Exception {
        String before = talk("7", "oi");
        String prepared = conversations.create();
        postJson("/chat", "{\"conversation_id\":\"" + prepared + "\",\"prompt\":\"guarde\",\"files\":[{\"name\":\"nota.pdf\",\"data\":\""
                + Pdfs.dataUrl(Pdfs.of("Total 382,50")) + "\"}]}").andExpect(status().isOk());

        choose("7", prepared).andExpect(status().isOk()).andExpect(jsonPath("$.id").value("7")).andExpect(jsonPath("$.thread_id").value(prepared));
        assertThat(talk("7", "qual o total?")).isEqualTo(prepared);

        assertThat(model.lastRequest().messages().toString()).contains("Total 382,50", "qual o total?");
        assertThat(userTexts(prepared)).containsExactly("guarde", "qual o total?");
        assertThat(userTexts(before)).containsExactly("oi");
    }

    @Test
    void aNewThreadLeavesTheOldOneWhichCanBeChosenAgain() throws Exception {
        String first = talk("7", "oi");
        choose("7", null).andExpect(status().isOk()).andExpect(jsonPath("$.thread_id").value((Object) null));
        String second = talk("7", "recomeço");
        assertThat(second).isNotEqualTo(first);
        assertThat(model.lastRequest().messages()).hasSize(1);
        assertThat(userTexts(first)).containsExactly("oi");

        choose("7", first).andExpect(status().isOk());
        assertThat(talk("7", "voltei")).isEqualTo(first);
        assertThat(threadOf("7")).isEqualTo(first);
    }

    @Test
    void aMessageBeingAnsweredEndsInItsThread() throws Exception {
        String first = talk("7", "oi");
        CountDownLatch release = new CountDownLatch(1);
        model.enqueueBlockingText(release, "primeira");
        telegram.text("7", "um");
        await().until(() -> model.calls() == 2);
        String chosen = conversations.create();
        choose("7", chosen).andExpect(status().isOk());
        telegram.text("7", "dois");
        release.countDown();

        assertThat(awaitFinished(3).threadId()).isEqualTo(chosen);
        assertThat(userTexts(first)).containsExactly("oi", "um");
        assertThat(userTexts(chosen)).containsExactly("dois");
    }

    @Test
    void aThreadChosenWhileTheFileIsReadGetsTheMessage() throws Exception {
        talk("7", "oi");
        audio.release = new CountDownLatch(1);
        telegram.media("7", "\"voice\":{\"file_id\":\"v1\",\"duration\":4,\"mime_type\":\"audio/ogg\",\"file_size\":3}");
        await().until(() -> store.messages(channelId, 1, null).data().getFirst().inbound() == Inbound.READING);
        String chosen = conversations.create();
        choose("7", chosen).andExpect(status().isOk());
        audio.release.countDown();

        assertThat(awaitFinished(2).threadId()).isEqualTo(chosen);
    }

    @Test
    void aThreadChosenWhileAnotherIsCreatedWinsAndNoEmptyThreadIsLeft() throws Exception {
        String chosen = conversations.create();
        String[] created = new String[1];
        doAnswer(call -> {
            created[0] = (String) call.callRealMethod();
            choose("7", chosen).andExpect(status().isOk());
            return created[0];
        }).when(conversations).create(anyMap());

        assertThat(talk("7", "oi")).isEqualTo(chosen);
        assertThat(created[0]).isNotNull().isNotEqualTo(chosen);
        assertThat(conversations.exists(created[0])).isFalse();
    }

    @Test
    void invalidChoicesChangeNothing() throws Exception {
        String thread = talk("7", "oi");
        for (String json : List.of("{}", "{\"thread_id\":\"\"}", "{\"thread_id\":5}", "{\"thread_id\":\"thread_none\"}", "[]")) {
            postJson("/channels/{c}/contacts/7", json, channelId).andExpect(status().isBadRequest());
        }
        choose("99", thread).andExpect(status().isNotFound());
        postJson("/channels/chn_none/contacts/7", "{\"thread_id\":null}").andExpect(status().isNotFound());
        assertThat(threadOf("7")).isEqualTo(thread);
    }

    @Test
    void theThreadOfSomeoneElseIsRefused() throws Exception {
        String seven = talk("7", "oi");
        String eight = talk("8", "oi");
        choose("7", eight).andExpect(status().isConflict()).andExpect(jsonPath("$.error.message").value(containsString("Ana Lima")));

        // No longer the current one of anybody, but the conversation is still of the other person
        choose("8", null).andExpect(status().isOk());
        choose("7", eight).andExpect(status().isConflict());
        assertThat(threadOf("7")).isEqualTo(seven);
        choose("8", eight).andExpect(status().isOk());

        // Chosen, with no message yet
        String prepared = conversations.create();
        choose("8", prepared).andExpect(status().isOk());
        choose("8", prepared).andExpect(status().isOk());
        choose("7", prepared).andExpect(status().isConflict());
    }

    @Test
    void anotherAssistantStartsANewThreadEvenAfterAChoice() throws Exception {
        talk("7", "oi");
        String chosen = conversations.create();
        choose("7", chosen).andExpect(status().isOk());
        String other = JsonPath.read(body(postJson("/v1/assistants", "{\"model\":\"stub:stub-model\"}")), "$.id");
        postJson("/channels/{id}", "{\"assistant_id\":\"" + other + "\"}", channelId).andExpect(status().isOk());

        assertThat(threadOf("7")).isNull();
        assertThat(talk("7", "e agora?")).isNotEqualTo(chosen);
    }

    @Test
    void theSummaryTellsWhoUsesTheThread() throws Exception {
        String thread = talk("7", "oi");
        String chosen = conversations.create();
        assertThat(contactIn(thread)).isEqualTo("7");
        assertThat(contactIn(chosen)).isNull();

        choose("7", chosen).andExpect(status().isOk());
        assertThat(contactIn(thread)).isNull();
        assertThat(contactIn(chosen)).isEqualTo("7");
        assertThat(JsonPath.<List<Object>>read(body(mvc.perform(get("/threads/summaries"))),
                "$[?(@.conversation_id=='" + chosen + "')].contact.channel_id")).containsExactly(channelId);
    }

    private String contactIn(String threadId) throws Exception {
        List<Map<String, Object>> contact = JsonPath.read(body(mvc.perform(get("/threads/summaries"))),
                "$[?(@.conversation_id=='" + threadId + "')].contact");
        assertThat(contact).hasSize(1);
        return contact.getFirst() == null ? null : (String) contact.getFirst().get("id");
    }
}
