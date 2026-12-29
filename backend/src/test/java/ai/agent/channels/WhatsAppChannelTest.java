package ai.agent.channels;

import ai.agent.channels.ChannelMessage.Audio;
import ai.agent.channels.ChannelMessage.Inbound;
import ai.agent.channels.ChannelMessage.Output;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.support.FakeOpenAiAudio;
import ai.agent.support.FakeWhatsApp;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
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

import static ai.agent.support.FakeWhatsApp.APP_SECRET;
import static ai.agent.support.FakeWhatsApp.PHONE_ID;
import static ai.agent.support.FakeWhatsApp.TOKEN;
import static ai.agent.support.FakeWhatsApp.notification;
import static ai.agent.support.FakeWhatsApp.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole WhatsApp channel over a fake Graph API: configuration, webhook, answering, media and Meta's refusals. */
@SpringBootTest(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.channels.run-poll=20ms",
        "agent.llm.providers.openai.api-key=" + FakeOpenAiAudio.KEY, "agent.llm.providers.openai.discover=false", "agent.llm.max-retries=0"})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class WhatsAppChannelTest {

    private static final String ANA = "5511987654321";
    private static final String VOICE = "\"type\":\"audio\",\"audio\":{\"id\":\"v1\",\"mime_type\":\"audio/ogg; codecs=opus\",\"voice\":true}";
    private static final FakeWhatsApp meta = new FakeWhatsApp();
    private static final FakeOpenAiAudio audio = new FakeOpenAiAudio();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.whatsapp.api-url", meta::url);
        registry.add("agent.llm.providers.openai.base-url", audio::url);
        registry.add("agent.data-dir", dataDir::toString);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private ChannelStore store;

    private String assistantId;
    private int next;

    @BeforeEach
    void setUp() throws Exception {
        meta.reset();
        audio.reset();
        model.reset();
        assistantId = read(postJson("/v1/assistants", "{\"model\":\"stub:stub-model\"}"), "$.id");
    }

    @AfterEach
    void removeChannels() throws Exception {
        for (Channel channel : store.channels()) {
            mvc.perform(delete("/channels/{id}", channel.id())).andExpect(status().isOk());
        }
    }

    @AfterAll
    static void close() {
        meta.close();
        audio.close();
    }

    private ResultActions postJson(String path, String json, Object... vars) throws Exception {
        return mvc.perform(post(path, vars).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private <T> T read(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), path);
    }

    private ResultActions create(String phoneId, String token, String extra) throws Exception {
        return postJson("/channels", "{\"type\":\"whatsapp\",\"name\":\"Loja\",\"assistant_id\":\"" + assistantId + "\",\"phone_number_id\":\"" + phoneId
                + "\",\"access_token\":\"" + token + "\",\"app_secret\":\"" + APP_SECRET + "\",\"failure_text\":\"falha\",\"refusal_text\":\"recusa\"" + extra + "}");
    }

    private String channel(String extra) throws Exception {
        return read(create(PHONE_ID, TOKEN, extra).andExpect(status().isOk()), "$.id");
    }

    private String active(String extra) throws Exception {
        String id = channel(extra);
        postJson("/channels/{id}/activate", "", id).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        meta.calls.clear();
        return id;
    }

    private ResultActions deliver(String channelId, String body, String signature) throws Exception {
        var request = post("/public/whatsapp/{id}/webhook", channelId).contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(signature == null ? request : request.header("X-Hub-Signature-256", signature));
    }

    private void deliver(String channelId, String fields) throws Exception {
        String body = notification(PHONE_ID, "wamid." + ++next, ANA, fields);
        deliver(channelId, body, FakeWhatsApp.signature(body)).andExpect(status().isOk()).andExpect(content().string(""));
    }

    private List<ChannelMessage> messages(String channelId) {
        return store.messages(channelId, 20, null).data();
    }

    /** The newest message, when all {@code count} are finished. */
    private ChannelMessage finished(String channelId, int count) {
        await().atMost(Duration.ofSeconds(12)).pollInterval(Duration.ofMillis(20)).until(() -> messages(channelId).size() == count
                && messages(channelId).stream().allMatch(ChannelMessage::finished));
        return messages(channelId).getFirst();
    }

    private ResultActions verify(String channelId, String token) throws Exception {
        return mvc.perform(get("/public/whatsapp/{id}/webhook", channelId).param("hub.mode", "subscribe").param("hub.verify_token", token)
                .param("hub.challenge", "123"));
    }

    // --- Configuration ---

    @Test
    void createdInactiveWithoutShowingTheSecrets(CapturedOutput output) throws Exception {
        ResultActions created = create(PHONE_ID, TOKEN, ",\"allowed_numbers\":[\"5511987654321\"]").andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("whatsapp")).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.connection.status").value("inactive")).andExpect(jsonPath("$.bot").isEmpty())
                .andExpect(jsonPath("$.whatsapp.display_phone").value("+55 11 90000-0000"))
                .andExpect(jsonPath("$.whatsapp.verified_name").value("Loja Teste"))
                .andExpect(jsonPath("$.whatsapp.webhook_path").value(matchesPattern("/public/whatsapp/chn_[A-Za-z0-9]{24}/webhook")))
                .andExpect(jsonPath("$.whatsapp.verify_token").value(matchesPattern("[A-Za-z0-9]{32}")))
                .andExpect(jsonPath("$.whatsapp.access_token_hint").value("EAAt…WXYZ"))
                .andExpect(jsonPath("$.whatsapp.app_secret_hint").value("0123…cdef"))
                .andExpect(jsonPath("$.whatsapp.allowed_numbers[0]").value("5511987654321"))
                .andExpect(jsonPath("$.whatsapp.verified_at").isEmpty());
        assertThat(created.andReturn().getResponse().getContentAsString()).doesNotContain(TOKEN).doesNotContain(APP_SECRET).doesNotContain("encrypted");
        assertThat(mvc.perform(get("/channels")).andReturn().getResponse().getContentAsString()).doesNotContain(TOKEN).doesNotContain(APP_SECRET);
        assertThat(Files.readString(dataDir.resolve("channels.json"))).doesNotContain(TOKEN).doesNotContain(APP_SECRET);
        assertThat(output.getAll()).doesNotContain(TOKEN).doesNotContain(APP_SECRET);
    }

    @Test
    void invalidChannelsAreNotStored() throws Exception {
        String[][] wrong = {
                {"type", "{\"type\":\"sms\",\"name\":\"x\"}"},
                {"phone_number_id", "{\"type\":\"whatsapp\",\"name\":\"x\",\"assistant_id\":\"A\",\"access_token\":\"t\",\"app_secret\":\"s\"}"},
                {"access_token", "{\"type\":\"whatsapp\",\"name\":\"x\",\"assistant_id\":\"A\",\"phone_number_id\":\"1\",\"app_secret\":\"s\"}"},
                {"app_secret", "{\"type\":\"whatsapp\",\"name\":\"x\",\"assistant_id\":\"A\",\"phone_number_id\":\"1\",\"access_token\":\"t\"}"}};
        for (String[] each : wrong) {
            postJson("/channels", each[1].replace("\"A\"", "\"" + assistantId + "\"")).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.message").value(containsString(each[0])));
        }
        create(PHONE_ID, "outro-token", "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value(containsString("access_token")));
        create("999", TOKEN, "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value(containsString("phone_number_id")));
        create("+55 11", TOKEN, "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value(containsString("phone_number_id")));
        create(PHONE_ID, TOKEN, ",\"required_group_id\":\"-100\"").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value(containsString("required_group_id")));
        for (String number : List.of("\"+55 11\"", "\"abc\"", "\"0123456789\"", "5511987654321")) {
            create(PHONE_ID, TOKEN, ",\"allowed_numbers\":[" + number + "]").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.message").value(containsString("allowed_numbers")));
        }
        assertThat(store.channels()).isEmpty();

        channel("");
        create(PHONE_ID, TOKEN, "").andExpect(status().isConflict()).andExpect(jsonPath("$.error.message").value(containsString("Loja")));
        assertThat(store.channels()).hasSize(1);
    }

    @Test
    void anEmptySecretKeepsTheCurrentOneAndTheTypeNeverChanges() throws Exception {
        String id = channel("");
        Channel before = store.channel(id).orElseThrow();
        postJson("/channels/{id}", "{\"name\":\"Outra\",\"access_token\":\"\",\"app_secret\":null,\"type\":\"whatsapp\"}", id).andExpect(status().isOk());
        assertThat(store.channel(id)).contains(before.withName("Outra"));

        postJson("/channels/{id}", "{\"type\":\"telegram\"}", id).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value(containsString("type")));
        postJson("/channels/{id}", "{\"access_token\":\"outro\"}", id).andExpect(status().isBadRequest());
        postJson("/channels/{id}", "{\"access_token\":\"" + TOKEN + "\"}", id).andExpect(status().isOk());
        assertThat(store.channel(id).orElseThrow().encryptedToken()).isNotEqualTo(before.encryptedToken());
    }

    @Test
    void activatingChecksTheTokenAgain() throws Exception {
        String id = channel("");
        meta.failNext("number", 401, 190, "Session has expired", null);
        postJson("/channels/{id}/activate", "", id).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value(containsString("access_token")));
        assertThat(store.channel(id).orElseThrow().active()).isFalse();
        meta.failNext("number", 500, 1, "Unknown", null);
        postJson("/channels/{id}/activate", "", id).andExpect(status().isBadGateway());

        postJson("/channels/{id}/activate", "", id).andExpect(status().isOk()).andExpect(jsonPath("$.connection.status").value("connecting"));
        postJson("/channels/{id}/deactivate", "", id).andExpect(jsonPath("$.connection.status").value("inactive"));
    }

    // --- Webhook ---

    @Test
    void metaVerifiesTheWebhook() throws Exception {
        String id = active("");
        String token = store.channel(id).orElseThrow().whatsapp().verifyToken();
        verify(id, "errado").andExpect(status().isForbidden()).andExpect(content().string(""));
        verify("chn_nenhum", token).andExpect(status().isForbidden()).andExpect(content().string(""));
        mvc.perform(get("/public/whatsapp/{id}/webhook", id)).andExpect(status().isForbidden());
        verify(id, token).andExpect(status().isOk()).andExpect(content().string("123")).andExpect(content().contentTypeCompatibleWith("text/plain"));
        mvc.perform(get("/channels/{id}", id)).andExpect(jsonPath("$.whatsapp.verified_at").isNumber())
                .andExpect(jsonPath("$.connection.status").value("connected"));

        String another = read(postJson("/channels/{id}/verify-token", "", id).andExpect(status().isOk()), "$.whatsapp.verify_token");
        verify(id, token).andExpect(status().isForbidden());
        verify(id, another).andExpect(status().isOk());
    }

    @Test
    void onlySignedNotificationsAreRead() throws Exception {
        String id = active("");
        String body = notification(PHONE_ID, "wamid.x", ANA, text("oi"));
        deliver(id, body, null).andExpect(status().isUnauthorized());
        deliver(id, body, FakeWhatsApp.signature(body + " ")).andExpect(status().isUnauthorized());
        deliver("chn_nenhum", body, FakeWhatsApp.signature(body)).andExpect(status().isUnauthorized());
        String large = body + " ".repeat(WhatsAppWebhookController.MAX_BODY);
        deliver(id, large, FakeWhatsApp.signature(large)).andExpect(status().isContentTooLarge());
        assertThat(messages(id)).isEmpty();
        assertThat(store.channel(id).orElseThrow().whatsapp().lastEventAt()).isNull();
    }

    @Test
    void ignoredNotificationsAreAccepted() throws Exception {
        String id = active("");
        String other = notification("999", "wamid.o", ANA, text("oi"));
        deliver(id, other, FakeWhatsApp.signature(other)).andExpect(status().isOk());
        deliver(id, "\"type\":\"location\",\"location\":{\"latitude\":1}");
        deliver(id, VOICE); // the channel has no transcription model
        String status = FakeWhatsApp.envelope(PHONE_ID, "\"statuses\":[{\"id\":\"wamid.2\",\"status\":\"delivered\"}]");
        deliver(id, status, FakeWhatsApp.signature(status)).andExpect(status().isOk());
        await().atMost(Duration.ofSeconds(3)).until(() -> store.channel(id).orElseThrow().whatsapp().lastEventAt() != null);

        postJson("/channels/{id}/deactivate", "", id);
        deliver(id, text("oi"));
        assertThat(messages(id)).isEmpty();
    }

    @Test
    void aChannelHasALimitOfNotifications() throws Exception {
        String id = active("");
        String body = FakeWhatsApp.envelope(PHONE_ID, "\"statuses\":[]");
        String signature = FakeWhatsApp.signature(body);
        int refused = 0;
        // Twice the limit: enough even when the minute changes on the way
        for (int i = 0; i < 2 * WhatsAppWebhookController.MAX_PER_MINUTE + 1; i++) {
            refused += deliver(id, body, signature).andReturn().getResponse().getStatus() == 429 ? 1 : 0;
        }
        assertThat(refused).isPositive();
    }

    // --- Answering ---

    @Test
    void aTextIsAnsweredOnceAsAFormattedReply() throws Exception {
        String id = active("");
        model.enqueueText("**Pedido A-1001**: pago");
        String body = notification(PHONE_ID, "wamid.unica", ANA, text("cadê?"));
        deliver(id, body, FakeWhatsApp.signature(body)).andExpect(status().isOk());
        deliver(id, body, FakeWhatsApp.signature(body)).andExpect(status().isOk());

        ChannelMessage answered = finished(id, 1);
        assertThat(answered.output()).isEqualTo(Output.SENT);
        assertThat(answered.contactName()).isEqualTo("Ana");
        assertThat(meta.texts).containsExactly("*Pedido A-1001*: pago");
        assertThat(meta.bodies("text").getFirst().path("to").asString()).isEqualTo(ANA);
        assertThat(meta.bodies("text").getFirst().path("context").path("message_id").asString()).isEqualTo("wamid.unica");
        await().atMost(Duration.ofSeconds(3)).until(() -> !meta.bodies("read").isEmpty());
        assertThat(meta.bodies("read").getFirst().path("message_id").asString()).isEqualTo("wamid.unica");
        assertThat(meta.bodies("read").getFirst().has("typing_indicator")).isTrue();

        deliver(id, text("e agora?"));
        assertThat(finished(id, 2).threadId()).isEqualTo(answered.threadId());
    }

    @Test
    void withoutTypingTheMessageIsOnlyMarkedAsRead() throws Exception {
        String id = active(",\"typing\":false");
        meta.failNext("read", 400, 131009, "Parameter value is not valid", null);
        deliver(id, text("oi"));
        assertThat(finished(id, 1).output()).isEqualTo(Output.SENT);
        await().atMost(Duration.ofSeconds(3)).until(() -> !meta.bodies("read").isEmpty());
        assertThat(meta.bodies("read")).hasSize(1).allSatisfy(b -> assertThat(b.has("typing_indicator")).isFalse());
    }

    @Test
    void whoHidesTheNumberIsAnswered() throws Exception {
        String id = active("");
        String body = FakeWhatsApp.envelope(PHONE_ID, "\"contacts\":[{\"profile\":{\"username\":\"bia\"},\"user_id\":\"BR.99\"}],"
                + "\"messages\":[{\"from_user_id\":\"BR.99\",\"id\":\"wamid.bia\"," + text("oi") + "}]");
        deliver(id, body, FakeWhatsApp.signature(body)).andExpect(status().isOk());
        assertThat(finished(id, 1).contactId()).isEqualTo("BR.99");
        assertThat(meta.bodies("text").getFirst().path("recipient").asString()).isEqualTo("BR.99");
    }

    @Test
    void onlyAllowedNumbersAreAnswered() throws Exception {
        String id = active(",\"allowed_numbers\":[\"5521900000000\"]");
        deliver(id, text("oi"));
        ChannelMessage refused = finished(id, 1);
        assertThat(refused.inbound()).isEqualTo(Inbound.REJECTED);
        assertThat(refused.runId()).isNull();
        assertThat(meta.texts).containsExactly("recusa");

        // The id of an older Brazilian account has no 9
        postJson("/channels/{id}", "{\"allowed_numbers\":[\"" + ANA + "\"]}", id).andExpect(status().isOk());
        String body = notification(PHONE_ID, "wamid.sem9", "551187654321", text("oi"));
        deliver(id, body, FakeWhatsApp.signature(body)).andExpect(status().isOk());
        assertThat(finished(id, 2).inbound()).isEqualTo(Inbound.ACCEPTED);
    }

    @Test
    void aLongAnswerGoesInPartsAndTryingAgainContinues() throws Exception {
        String id = active("");
        model.enqueueText("a".repeat(9000));
        meta.failNext("text", 429, 130429, "Rate limit hit", 0);
        meta.passNext("text");
        meta.failNext("text", 400, 131026, "Message undeliverable", null);
        deliver(id, text("conte tudo"));
        ChannelMessage failed = finished(id, 1);
        assertThat(failed.output()).isEqualTo(Output.FAILED);
        assertThat(meta.texts).hasSize(1);

        postJson("/channels/{c}/messages/{m}/retry", "", id, failed.id()).andExpect(status().isOk());
        assertThat(finished(id, 1).output()).isEqualTo(Output.SENT);
        assertThat(meta.texts).extracting(String::length).containsExactly(4096, 4096, 808);
        assertThat(meta.bodies("text").getLast().has("context")).isFalse();
    }

    @Test
    void aClosedWindowIsExplainedAndCanBeTriedAgain() throws Exception {
        String id = active("");
        meta.failNext("text", 400, 131047, "Re-engagement message", null);
        deliver(id, text("oi"));
        ChannelMessage failed = finished(id, 1);
        assertThat(failed.output()).isEqualTo(Output.FAILED);
        assertThat(failed.outputError()).contains("only the contact can resume");
        assertThat(meta.bodies("text")).hasSize(1);

        postJson("/channels/{c}/messages/{m}/retry", "", id, failed.id()).andExpect(status().isOk());
        assertThat(finished(id, 1).output()).isEqualTo(Output.SENT);
        assertThat(meta.texts).hasSize(1);
    }

    private void undelivered(String channelId, String tag) throws Exception {
        String body = FakeWhatsApp.undelivered(tag, 130497, "Business account is restricted from messaging users in this country.");
        deliver(channelId, body, FakeWhatsApp.signature(body)).andExpect(status().isOk());
    }

    @Test
    void anAnswerMetaAcceptedAndDidNotDeliverIsAFailure() throws Exception {
        String id = active("");
        model.enqueueText("a".repeat(9000));
        deliver(id, text("conte tudo"));
        ChannelMessage sent = finished(id, 1);
        assertThat(sent.output()).isEqualTo(Output.SENT);
        assertThat(meta.bodies("text")).extracting(b -> b.path("biz_opaque_callback_data").asString())
                .containsExactly(sent.id() + "/0", sent.id() + "/1", sent.id() + "/2");

        undelivered(id, "de outro sistema");
        undelivered(id, "chm_nenhuma/0");
        assertThat(messages(id)).containsExactly(sent);

        undelivered(id, sent.id() + "/2");
        undelivered(id, sent.id() + "/1");
        mvc.perform(get("/channels/{id}/messages", id)).andExpect(jsonPath("$.data[0].output.status").value("failed"))
                .andExpect(jsonPath("$.data[0].output.error").value("Business account is restricted from messaging users in this country. (130497)"))
                .andExpect(jsonPath("$.data[0].can_retry").value(true));

        // Only what did not arrive goes again
        meta.texts.clear();
        postJson("/channels/{c}/messages/{m}/retry", "", id, sent.id()).andExpect(status().isOk());
        ChannelMessage again = finished(id, 1);
        assertThat(again.output()).isEqualTo(Output.SENT);
        assertThat(again.outputError()).isNull();
        assertThat(meta.texts).extracting(String::length).containsExactly(4096, 808);
    }

    @Test
    void anotherChannelCannotChangeTheMessage() throws Exception {
        String id = active("");
        Channel other = store.channel(id).orElseThrow().withId("chn_outro");
        store.saveChannel(other);
        ChannelMessage sent = ChannelMessage.received("chm_outro", other, 1, ANA, "Ana", "oi", null, 0).withOutput(Output.SENT).withFinishedAt(1L);
        store.receive(sent);
        undelivered(id, "chm_outro/0");
        assertThat(store.message("chm_outro")).contains(sent);
    }

    /** The notice can arrive before the server finishes sending. */
    @Test
    void aFailureDuringTheSendingIsKept() {
        ChannelMessage sending = ChannelMessage.received("chm_1", new Channel("chn_1", 0, "Loja", 0, null, null, null, null, null,
                null, true, null, null, null, ChannelType.WHATSAPP, null, null),
                1, ANA, "Ana", "oi", null, 0).withOutput(Output.SENDING).withPartsSent(1);
        ChannelMessage noted = sending.undelivered(0, "erro");
        assertThat(noted.output()).isEqualTo(Output.SENDING);
        assertThat(noted.outputError()).isEqualTo("erro");
        assertThat(noted.partsSent()).isZero();
        assertThat(sending.withOutput(Output.PENDING).undelivered(0, "erro").outputError()).isNull();
        assertThat(sending.withAudio(Audio.SENT).undelivered(null, "erro").audio()).isEqualTo(Audio.FAILED);
    }

    // --- Media ---

    @Test
    void aVoiceNoteIsTranscribedAndAnsweredInAudio() throws Exception {
        String id = active(",\"transcription_model\":\"openai:whisper-1\",\"speech_model\":\"openai:tts-1\",\"speech_voice\":\"nova\",\"audio_reply\":\"on_audio\"");
        meta.files.put("v1", OggDurationTest.voice(Duration.ofSeconds(4)));
        deliver(id, VOICE);
        ChannelMessage answered = finished(id, 1);
        assertThat(answered.audio()).isEqualTo(Audio.SENT);
        assertThat(conversations.messages(answered.threadId()).stream().filter(m -> m.role() == StoredMessage.Role.USER).map(StoredMessage::content))
                .containsExactly("que horas fecha?");
        assertThat(meta.texts).hasSize(1);
        assertThat(meta.bodies("upload").getFirst().path("raw").asString()).contains(FakeOpenAiAudio.MP3);
        assertThat(meta.bodies("audio").getFirst().path("audio").path("id").asString()).isEqualTo("media-1");

        meta.failNext("upload", 400, 131053, "Media upload error", null);
        deliver(id, VOICE);
        ChannelMessage withoutAudio = finished(id, 2);
        assertThat(withoutAudio.output()).isEqualTo(Output.SENT);
        assertThat(withoutAudio.audio()).isEqualTo(Audio.FAILED);
        assertThat(withoutAudio.audioError()).contains("Media upload error");
    }

    @Test
    void aLongVoiceNoteIsNotTranscribed() throws Exception {
        String id = active(",\"transcription_model\":\"openai:whisper-1\"");
        meta.files.put("v1", OggDurationTest.voice(Duration.ofMinutes(11)));
        deliver(id, VOICE);
        assertThat(finished(id, 1).inboundError()).contains("AGENT_CHANNELS_MAX_AUDIO");
        assertThat(audio.calls).isEmpty();
    }

    @Test
    void anImageIsReadAndARefusedDownloadIsAFailure() throws Exception {
        String id = active(",\"image_model\":\"stub:vision\"");
        String image = "\"type\":\"image\",\"image\":{\"id\":\"i1\",\"mime_type\":\"image/jpeg\",\"caption\":\"é este?\"}";
        meta.files.put("i1", "foto".getBytes());
        deliver(id, image);
        assertThat(finished(id, 1).text()).startsWith("é este?").contains(ChannelMedia.IMAGE_MARKER);

        meta.files.clear();
        deliver(id, image);
        ChannelMessage failed = finished(id, 2);
        assertThat(failed.inbound()).isEqualTo(Inbound.FAILED);
        assertThat(failed.inboundError()).contains("does not exist");
        assertThat(meta.texts.getLast()).isEqualTo("falha");
    }

    @Test
    void theLogsNeverHaveTheWholeNumber(CapturedOutput output) throws Exception {
        String id = active("");
        meta.failNext("text", 400, 131026, "Message undeliverable", null);
        deliver(id, text("oi"));
        finished(id, 1);
        assertThat(output.getAll()).doesNotContain(ANA);
    }
}
