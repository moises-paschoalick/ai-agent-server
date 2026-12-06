package ai.agent.channels;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditQuery;
import ai.agent.channels.ChannelMessage.Inbound;
import ai.agent.channels.ChannelMessage.Output;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.runs.RunStore;
import ai.agent.support.FakeOpenAiAudio;
import ai.agent.support.FakeTelegram;
import ai.agent.support.Pdfs;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.model.output.TokenUsage;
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
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static ai.agent.support.FakeTelegram.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Audio and images received by a channel, and answers as voice, over a fake Telegram and a fake audio API. */
@SpringBootTest(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.channels.run-poll=20ms",
        "agent.llm.providers.openai.api-key=" + FakeOpenAiAudio.KEY, "agent.llm.providers.openai.discover=false", "agent.llm.max-retries=0"})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class ChannelMediaTest {

    private static final FakeTelegram telegram = new FakeTelegram();
    private static final FakeOpenAiAudio audio = new FakeOpenAiAudio();

    private static final String TRANSCRIBES = ",\"transcription_model\":\"openai:whisper-1\"";
    private static final String READS_IMAGES = ",\"image_model\":\"stub:vision\"";
    private static final String SPEAKS = ",\"speech_model\":\"openai:tts-1\",\"speech_voice\":\"nova\",\"audio_reply\":";
    private static final String VOICE = "\"voice\":{\"file_id\":\"v1\",\"duration\":4,\"mime_type\":\"audio/ogg\",\"file_size\":3}";
    private static final String PHOTO = "\"photo\":[{\"file_id\":\"p1\",\"file_size\":4}]";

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
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private RunStore runs;
    @Autowired
    private ChannelStore store;
    @Autowired
    private AuditLog audit;

    private String assistantId;

    @BeforeEach
    void setUp() throws Exception {
        telegram.reset();
        telegram.files.put("v1", "som".getBytes());
        telegram.files.put("p1", "foto".getBytes());
        audio.reset();
        model.reset();
        assistantId = JsonPath.read(body(postJson("/v1/assistants", "{\"model\":\"stub:stub-model\"}")), "$.id");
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

    private ResultActions createChannel(String extra) throws Exception {
        return postJson("/channels", "{\"name\":\"Atendimento\",\"bot_token\":\"" + TOKEN + "\",\"assistant_id\":\"" + assistantId + "\""
                + ",\"failure_text\":\"falha\",\"refusal_text\":\"recusa\"" + extra + "}");
    }

    private String connected(String extra) throws Exception {
        String id = JsonPath.read(body(createChannel(extra).andExpect(status().isOk())), "$.id");
        postJson("/channels/{id}/activate", "{}", id).andExpect(status().isOk());
        return id;
    }

    private ChannelMessage message(String channelId, int index) {
        return store.messages(channelId, 20, null).data().get(index);
    }

    private ChannelMessage awaitFinished(String channelId, int count) {
        await().atMost(Duration.ofSeconds(8)).pollInterval(Duration.ofMillis(20)).until(() -> {
            List<ChannelMessage> all = store.messages(channelId, 20, null).data();
            return all.size() == count && all.stream().allMatch(ChannelMessage::finished);
        });
        return message(channelId, 0);
    }

    private void awaitReading(String channelId) {
        await().atMost(Duration.ofSeconds(8)).until(() -> !store.messages(channelId, 1, null).data().isEmpty()
                && message(channelId, 0).inbound() == Inbound.READING);
    }

    private void retry(String channelId) throws Exception {
        postJson("/channels/{c}/messages/{m}/retry", "", channelId, message(channelId, 0).id()).andExpect(status().isOk());
    }

    private List<String> sentTexts() {
        return telegram.sent.stream().map(FakeTelegram.Sent::text).toList();
    }

    private List<String> userTexts(String threadId) {
        return conversations.messages(threadId).stream().filter(m -> m.role() == StoredMessage.Role.USER).map(StoredMessage::content).toList();
    }

    private AuditEvent lastMediaCall() {
        return audit.query(new AuditQuery(null, null, null, AuditEvent.MEDIA_CALL, null, 1)).getFirst();
    }

    // --- Configuration ---

    @Test
    void modelsAreSavedAndCleared() throws Exception {
        String id = JsonPath.read(body(createChannel(TRANSCRIBES + READS_IMAGES + SPEAKS + "\"on_audio\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.transcription_model").value("openai:whisper-1"))
                .andExpect(jsonPath("$.image_model").value("stub:vision"))
                .andExpect(jsonPath("$.audio_reply").value("on_audio"))
                .andExpect(jsonPath("$.speech_model").value("openai:tts-1"))
                .andExpect(jsonPath("$.speech_voice").value("nova"))), "$.id");
        postJson("/channels/{id}", "{\"name\":\"Outro\"}", id).andExpect(jsonPath("$.image_model").value("stub:vision"))
                .andExpect(jsonPath("$.audio_reply").value("on_audio"));
        postJson("/channels/{id}", "{\"transcription_model\":null,\"image_model\":\"\",\"audio_reply\":\"never\",\"speech_model\":null}", id)
                .andExpect(status().isOk()).andExpect(jsonPath("$.transcription_model").isEmpty())
                .andExpect(jsonPath("$.image_model").isEmpty()).andExpect(jsonPath("$.speech_model").isEmpty());
    }

    @Test
    void invalidSettingsNameTheFieldAndChangeNothing() throws Exception {
        String id = JsonPath.read(body(createChannel("").andExpect(jsonPath("$.audio_reply").value("never"))), "$.id");
        Channel before = store.channel(id).orElseThrow();
        String[][] wrong = {{"transcription_model", "{\"transcription_model\":\"stub:x\"}"}, {"image_model", "{\"image_model\":\"offline:x\"}"},
                {"image_model", "{\"image_model\":\"sem-provedor\"}"}, {"speech_model", "{\"audio_reply\":\"always\",\"speech_voice\":\"nova\"}"},
                {"speech_voice", "{\"audio_reply\":\"always\",\"speech_model\":\"openai:tts-1\"}"}, {"audio_reply", "{\"audio_reply\":\"sim\"}"}};
        for (String[] each : wrong) {
            postJson("/channels/{id}", each[1], id).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.message").value(containsString(each[0])));
        }
        assertThat(store.channel(id)).contains(before);
    }

    @Test
    void theAudioLimitMustBeAPositiveDuration() {
        for (String wrong : List.of("0s", "-1m", "dez")) {
            assertThatThrownBy(() -> new ChannelMedia(null, null, wrong)).hasMessageContaining("AGENT_CHANNELS_MAX_AUDIO");
        }
    }

    // --- Input ---

    @Test
    void voiceIsTranscribedAndAnswered(CapturedOutput output) throws Exception {
        String id = connected(TRANSCRIBES);
        model.enqueueText("Às 18h.");
        telegram.media("7", VOICE);
        ChannelMessage done = awaitFinished(id, 1);

        assertThat(userTexts(done.threadId())).containsExactly("que horas fecha?");
        assertThat(sentTexts()).containsExactly("Às 18h.");
        assertThat(telegram.uploads).isEmpty();
        mvc.perform(get("/channels/{id}/messages", id)).andExpect(jsonPath("$.data[0].text").value("que horas fecha?"))
                .andExpect(jsonPath("$.data[0].media.type").value("audio")).andExpect(jsonPath("$.data[0].media.duration").value(4))
                .andExpect(jsonPath("$.data[0].message.status").value("accepted")).andExpect(jsonPath("$.data[0].audio").isEmpty());

        AuditEvent event = lastMediaCall();
        assertThat(event.model()).isEqualTo("openai:whisper-1");
        assertThat(event.outcome()).isEqualTo("success");
        assertThat(event.latencyMs()).isNotNull();
        assertThat(event.detail()).containsEntry("operation", "transcription").containsEntry("channel_id", id).hasSize(2);
        assertThat(event.toString()).doesNotContain("fecha");
        assertThat(output.getAll()).doesNotContain("que horas fecha");
    }

    @Test
    void anImageReachesTheAssistantAsTextAfterItsCaption() throws Exception {
        String id = connected(READS_IMAGES);
        model.enqueueText("Total: R$ 10\nUm recibo.", new TokenUsage(50, 8));
        model.enqueueText("Está certo.");
        telegram.media("7", "\"caption\":\"está certo?\"," + PHOTO);
        ChannelMessage done = awaitFinished(id, 1);

        assertThat(userTexts(done.threadId())).containsExactly("está certo?\n\n[Image sent by the user]\nTotal: R$ 10\nUm recibo.");
        assertThat(conversations.messages(done.threadId()).getFirst().images()).isEmpty();
        assertThat(sentTexts()).containsExactly("Está certo.");
        UserMessage asked = (UserMessage) model.requests().getFirst().messages().get(1);
        ImageContent image = (ImageContent) asked.contents().get(1);
        assertThat(image.image().mimeType()).isEqualTo("image/jpeg");
        assertThat(image.image().base64Data()).isEqualTo("Zm90bw==");
        assertThat(lastMediaCall().detail()).containsEntry("operation", "image_reading");
        assertThat(lastMediaCall().totalTokens()).isEqualTo(58);

        model.enqueueText("Um gato.");
        telegram.media("7", PHOTO);
        awaitFinished(id, 2);
        assertThat(userTexts(done.threadId())).last().isEqualTo("[Image sent by the user]\nUm gato.");
        assertThat(lastMediaCall().threadId()).isEqualTo(done.threadId());
    }

    @Test
    void mediaWithoutAModelIsIgnoredUntilOneIsChosen() throws Exception {
        String id = connected("");
        telegram.media("7", VOICE);
        telegram.media("7", PHOTO);
        telegram.text("7", "oi");
        awaitFinished(id, 1);
        assertThat(telegram.count("getFile")).isZero();

        // Without reconnecting the channel
        postJson("/channels/{id}", "{\"transcription_model\":\"openai:whisper-1\"}", id).andExpect(status().isOk());
        telegram.media("7", VOICE);
        assertThat(awaitFinished(id, 2).output()).isEqualTo(Output.SENT);
    }

    @Test
    void nothingIsDownloadedForWhoIsNotInTheGroup() throws Exception {
        String id = connected(TRANSCRIBES + ",\"required_group_id\":\"-1001\"");
        telegram.media("7", VOICE);
        assertThat(awaitFinished(id, 1).inbound()).isEqualTo(Inbound.REJECTED);
        assertThat(sentTexts()).containsExactly("recusa");
        assertThat(telegram.count("getFile")).isZero();
        assertThat(audio.calls).isEmpty();
    }

    @Test
    void limitsAreCheckedBeforeAnyModel() throws Exception {
        String id = connected(TRANSCRIBES + READS_IMAGES);
        telegram.media("7", VOICE.replace("\"duration\":4", "\"duration\":1500"));
        assertThat(awaitFinished(id, 1).inboundError()).contains("10 min");
        telegram.media("7", VOICE.replace("\"file_size\":3", "\"file_size\":20971521"));
        assertThat(awaitFinished(id, 2).inboundError()).contains("20 MB");
        assertThat(telegram.count("getFile")).isZero();

        // The size told is not trusted
        telegram.files.put("p1", new byte[5 * 1024 * 1024 + 1]);
        telegram.media("7", PHOTO);
        ChannelMessage large = awaitFinished(id, 3);
        assertThat(large.inbound()).isEqualTo(Inbound.FAILED);
        assertThat(large.inboundError()).contains("5 MB");
        assertThat(sentTexts()).containsExactly("falha", "falha", "falha");
        assertThat(audio.calls).isEmpty();
        assertThat(model.calls()).isZero();
    }

    @Test
    void anAudioWithoutSpeechIsNotRun() throws Exception {
        String id = connected(TRANSCRIBES);
        audio.transcription = " ";
        telegram.media("7", VOICE);
        ChannelMessage done = awaitFinished(id, 1);
        assertThat(done.inbound()).isEqualTo(Inbound.FAILED);
        assertThat(done.inboundError()).contains("No speech");
        assertThat(done.threadId()).isNull();
        assertThat(model.calls()).isZero();
    }

    @Test
    void aFailedReadingIsRepeatedWithoutLeakingTheKey(CapturedOutput output) throws Exception {
        String id = connected(TRANSCRIBES);
        audio.status = 404;
        telegram.media("7", VOICE);
        ChannelMessage failed = awaitFinished(id, 1);
        assertThat(failed.inbound()).isEqualTo(Inbound.FAILED);
        assertThat(failed.inboundError()).contains("does not have the model openai:whisper-1");
        assertThat(lastMediaCall().outcome()).isEqualTo("error");
        assertThat(lastMediaCall().errorCode()).isEqualTo("server_error");
        assertThat(sentTexts()).containsExactly("falha");
        assertThat(output.getAll()).doesNotContain(FakeOpenAiAudio.KEY);

        audio.status = 200;
        retry(id);
        assertThat(awaitFinished(id, 1).output()).isEqualTo(Output.SENT);
        assertThat(sentTexts()).containsExactly("falha", "stub joke");
    }

    @Test
    void aFailedRunIsRepeatedWithTheSameTranscription() throws Exception {
        String id = connected(TRANSCRIBES);
        model.enqueueFailure(new RateLimitException("slow down"));
        telegram.media("7", VOICE);
        assertThat(awaitFinished(id, 1).output()).isEqualTo(Output.NOTICE_SENT);

        retry(id);
        ChannelMessage done = awaitFinished(id, 1);
        assertThat(done.output()).isEqualTo(Output.SENT);
        assertThat(userTexts(done.threadId())).containsExactly("que horas fecha?");
        assertThat(audio.count("transcriptions")).isEqualTo(1);
    }

    @Test
    void aTextWaitsForTheAudioBeforeIt() throws Exception {
        String id = connected(TRANSCRIBES);
        audio.release = new CountDownLatch(1);
        model.enqueueText("primeira");
        model.enqueueText("segunda");
        telegram.media("7", VOICE);
        awaitReading(id);
        mvc.perform(get("/channels/{id}/messages", id)).andExpect(jsonPath("$.data[0].message.status").value("reading"))
                .andExpect(jsonPath("$.data[0].can_cancel").value(true));
        telegram.text("7", "e domingo?");
        await().until(() -> store.messages(id, 2, null).data().size() == 2);
        assertThat(message(id, 0).inbound()).isEqualTo(Inbound.QUEUED);

        audio.release.countDown();
        ChannelMessage last = awaitFinished(id, 2);
        assertThat(userTexts(last.threadId())).containsExactly("que horas fecha?", "e domingo?");
        assertThat(sentTexts()).containsExactly("primeira", "segunda");
    }

    @Test
    void cancelledWhileReadingDoesNotRunAndIsNotReadAgain() throws Exception {
        String id = connected(TRANSCRIBES);
        audio.release = new CountDownLatch(1);
        telegram.media("7", VOICE);
        awaitReading(id);
        postJson("/channels/{c}/messages/{m}/cancel", "", id, message(id, 0).id()).andExpect(status().isOk());
        audio.release.countDown();
        assertThat(awaitFinished(id, 1).inbound()).isEqualTo(Inbound.CANCELLED);
        assertThat(sentTexts()).containsExactly("falha");
        assertThat(model.calls()).isZero();

        retry(id);
        assertThat(awaitFinished(id, 1).output()).isEqualTo(Output.SENT);
        assertThat(audio.count("transcriptions")).isEqualTo(1);
    }

    // --- Output ---

    @Test
    void voiceAnswersOnlyVoiceInOnAudio() throws Exception {
        String id = connected(TRANSCRIBES + SPEAKS + "\"on_audio\"");
        telegram.text("7", "oi");
        assertThat(awaitFinished(id, 1).audio()).isNull();
        assertThat(telegram.uploads).isEmpty();

        model.enqueueText("Fecha às **18h**.");
        telegram.media("7", VOICE);
        assertThat(awaitFinished(id, 2).audio()).isEqualTo(ChannelMessage.Audio.SENT);
        assertThat(sentTexts()).containsExactly("stub joke", "Fecha às 18h.");
        assertThat(telegram.uploads).containsExactly(new FakeTelegram.Uploaded("sendVoice", "7", FakeOpenAiAudio.MP3));
        assertThat(audio.calls.getLast().body()).contains("Fecha às 18h.").contains("nova").doesNotContain("**");
        assertThat(lastMediaCall().detail()).containsEntry("operation", "speech");
        assertThat(telegram.calls.stream().map(c -> c.body().path("action").asString(""))).contains("record_voice");
        mvc.perform(get("/channels/{id}/messages", id)).andExpect(jsonPath("$.data[0].audio.status").value("sent"));
    }

    @Test
    void alwaysSpeaksAnswersButNotNotices() throws Exception {
        String id = connected(SPEAKS + "\"always\"");
        telegram.text("7", "oi");
        awaitFinished(id, 1);
        assertThat(telegram.uploads).hasSize(1);

        model.enqueueFailure(new RateLimitException("slow down"));
        telegram.text("7", "de novo");
        assertThat(awaitFinished(id, 2).audio()).isNull();
        assertThat(sentTexts()).containsExactly("stub joke", "falha");
        assertThat(telegram.uploads).hasSize(1);
    }

    @Test
    void aLongAnswerGoesOnlyAsText() throws Exception {
        String id = connected(SPEAKS + "\"always\"");
        model.enqueueText("a".repeat(4097));
        telegram.text("7", "conte tudo");
        ChannelMessage done = awaitFinished(id, 1);
        assertThat(done.output()).isEqualTo(Output.SENT);
        assertThat(done.audio()).isEqualTo(ChannelMessage.Audio.SKIPPED);
        assertThat(done.audioError()).contains("4096");
        assertThat(audio.calls).isEmpty();
    }

    @Test
    void aVoiceThatFailsDoesNotFailTheAnswer() throws Exception {
        String id = connected(SPEAKS + "\"always\"");
        audio.status = 400;
        telegram.text("7", "oi");
        ChannelMessage done = awaitFinished(id, 1);
        assertThat(done.output()).isEqualTo(Output.SENT);
        assertThat(done.audio()).isEqualTo(ChannelMessage.Audio.FAILED);
        assertThat(done.audioError()).contains("voice");
        assertThat(sentTexts()).containsExactly("stub joke");
        mvc.perform(get("/channels/{id}/messages", id)).andExpect(jsonPath("$.data[0].can_retry").value(false))
                .andExpect(jsonPath("$.data[0].output.status").value("sent")).andExpect(jsonPath("$.data[0].audio.status").value("failed"));

        audio.status = 200;
        telegram.dropNext("sendVoice");
        telegram.text("7", "de novo");
        assertThat(awaitFinished(id, 2).audio()).isEqualTo(ChannelMessage.Audio.FAILED);
        assertThat(telegram.count("sendVoice")).isEqualTo(1);
        assertThat(telegram.count("sendAudio")).isZero();
    }

    @Test
    void refusedAsVoiceGoesAsAnAudioFile() throws Exception {
        String id = connected(SPEAKS + "\"always\"");
        telegram.failNext("sendVoice", 400, "Bad Request: VOICE_MESSAGES_FORBIDDEN", null);
        telegram.text("7", "oi");
        assertThat(awaitFinished(id, 1).audio()).isEqualTo(ChannelMessage.Audio.SENT);
        assertThat(telegram.uploads).extracting(FakeTelegram.Uploaded::method).containsExactly("sendAudio");
    }

    // --- PDF and kept files ---

    private static final String PDF = "\"document\":{\"file_id\":\"d1\",\"mime_type\":\"application/pdf\",\"file_name\":\"nota.pdf\"}";

    private String fileUrl(String channelId) throws Exception {
        return JsonPath.read(body(mvc.perform(get("/channels/{id}/messages", channelId))), "$.data[0].media.url");
    }

    @Test
    void aPdfIsReadWithItsCaptionOnlyWhenTheChannelSaysSo() throws Exception {
        telegram.files.put("d1", Pdfs.of("Vencimento dia 10"));
        String id = connected("");
        telegram.media("7", PDF);
        telegram.text("7", "oi");
        model.enqueueText("Olá");
        awaitFinished(id, 1);

        postJson("/channels/{id}", "{\"read_pdf\":1}", id).andExpect(status().isBadRequest());
        postJson("/channels/{id}", "{\"read_pdf\":true}", id).andExpect(jsonPath("$.read_pdf").value(true))
                .andExpect(jsonPath("$.keep_files").value(false));
        model.enqueueText("Dia 10.");
        telegram.media("7", "\"caption\":\"quando vence?\"," + PDF);
        ChannelMessage message = awaitFinished(id, 2);
        assertThat(message.output()).isEqualTo(Output.SENT);
        assertThat(userTexts(message.threadId())).last()
                .isEqualTo("quando vence?\n\n[File sent by the user: nota.pdf]\n[Page 1]\nVencimento dia 10");
        assertThat(message.mediaId()).isNull();
        assertThat(fileUrl(id)).isNull();
    }

    @Test
    void aPdfThatCannotBeReadFailsWithTheReasonAndIsNotKept() throws Exception {
        telegram.files.put("d1", Pdfs.protectedBy("segredo", "Texto"));
        String id = connected(",\"read_pdf\":true,\"keep_files\":true");
        telegram.media("7", PDF);
        ChannelMessage message = awaitFinished(id, 1);
        assertThat(message.inbound()).isEqualTo(Inbound.FAILED);
        assertThat(message.inboundError()).contains("password");
        assertThat(message.mediaId()).isNull();
        assertThat(sentTexts()).containsExactly("falha");

        telegram.media("7", PDF.replace("\"file_name\"", "\"file_size\":11000000,\"file_name\""));
        assertThat(awaitFinished(id, 2).inboundError()).contains("10 MB");
    }

    @Test
    void theReceivedFileIsKeptUntilTheChannelIsDeleted() throws Exception {
        byte[] ogg = "OggS<script>".getBytes();
        telegram.files.put("v1", ogg);
        String id = connected(TRANSCRIBES + ",\"keep_files\":true");
        model.enqueueText("Às 18h.");
        telegram.media("7", VOICE.replace("audio/ogg", "text/html"));
        ChannelMessage message = awaitFinished(id, 1);
        String url = fileUrl(id);
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().contentType("audio/ogg")).andExpect(content().bytes(ogg));

        postJson("/channels/{id}", "{\"keep_files\":false}", id).andExpect(status().isOk());
        model.enqueueText("Sim.");
        telegram.media("7", VOICE);
        assertThat(awaitFinished(id, 2).mediaId()).isNull();
        mvc.perform(get(url)).andExpect(status().isOk());

        mvc.perform(delete("/channels/{id}", id)).andExpect(status().isOk());
        mvc.perform(get(url)).andExpect(status().isNotFound());
        assertThat(userTexts(message.threadId())).first().isEqualTo("que horas fecha?");
    }

    @Test
    void aMessageCancelledDuringTheReadingLeavesNoFile() throws Exception {
        String id = connected(TRANSCRIBES + ",\"keep_files\":true");
        audio.release = new CountDownLatch(1);
        telegram.media("7", VOICE);
        awaitReading(id);
        postJson("/channels/{c}/messages/{m}/cancel", "", id, message(id, 0).id()).andExpect(status().isOk());
        audio.release.countDown();
        assertThat(awaitFinished(id, 1).mediaId()).isNull();
    }
}
