package ai.agent.channels.telegram;

import ai.agent.media.MediaKind;
import ai.agent.support.FakeTelegram;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Duration;
import java.util.List;

import static ai.agent.support.FakeTelegram.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

@ExtendWith(OutputCaptureExtension.class)
class TelegramClientTest {

    private final FakeTelegram telegram = new FakeTelegram();
    private final TelegramClient client = new TelegramClient(telegram.url() + "/");

    @AfterEach
    void close() {
        telegram.close();
    }

    private TelegramException failure(Runnable call) {
        TelegramException e = catchThrowableOfType(TelegramException.class, call::run);
        assertThat(e).isNotNull();
        return e;
    }

    @Test
    void botAndWebhook() {
        assertThat(client.getMe(TOKEN)).isEqualTo(new TelegramClient.Bot(FakeTelegram.BOT_ID, "teste_bot"));
        assertThat(client.hasWebhook(TOKEN)).isFalse();
        telegram.webhook = "https://example.com/hook";
        assertThat(client.hasWebhook(TOKEN)).isTrue();
        client.deleteWebhook(TOKEN);
        assertThat(client.hasWebhook(TOKEN)).isFalse();
        assertThat(telegram.calls.get(3).body().path("drop_pending_updates").asBoolean(true)).isFalse();
    }

    @Test
    void updatesKeepOnlyWhatAChannelAnswers() {
        long first = telegram.text("7", "oi");
        telegram.update("{\"chat\":{\"id\":-1,\"type\":\"group\"},\"from\":{\"id\":7,\"first_name\":\"Ana\"},\"text\":\"oi\"}");
        telegram.update("{\"chat\":{\"id\":7,\"type\":\"private\"},\"from\":{\"id\":7,\"first_name\":\"Ana\"},\"photo\":[]}");

        List<TelegramUpdate> updates = client.getUpdates(TOKEN, null, Duration.ZERO);
        assertThat(updates).hasSize(3);
        assertThat(updates.getFirst()).isEqualTo(new TelegramUpdate(first, new TelegramUpdate.Message("7", "Ana Lima", "oi", null)));
        assertThat(updates.subList(1, 3)).extracting(TelegramUpdate::message).containsOnlyNulls();
        assertThat(client.getUpdates(TOKEN, updates.getLast().id() + 1, Duration.ZERO)).isEmpty();
    }

    private TelegramUpdate.Message received(String fields) {
        long id = telegram.media("7", fields);
        return client.getUpdates(TOKEN, id, Duration.ZERO).getFirst().message();
    }

    @Test
    void audioAndImages() {
        TelegramUpdate.Message voice = received("\"voice\":{\"file_id\":\"v1\",\"duration\":4,\"mime_type\":\"audio/ogg\",\"file_size\":900}");
        assertThat(voice.text()).isEmpty();
        assertThat(voice.media()).isEqualTo(new TelegramUpdate.Media(MediaKind.AUDIO, "v1", "audio/ogg", 900L, 4, null));
        assertThat(received("\"caption\":\"ouça\",\"audio\":{\"file_id\":\"a1\",\"duration\":9}"))
                .isEqualTo(new TelegramUpdate.Message("7", "Ana", "ouça", new TelegramUpdate.Media(MediaKind.AUDIO, "a1", "audio/mpeg", null, 9, null)));
        assertThat(received("\"photo\":[{\"file_id\":\"p\",\"file_size\":10},{\"file_id\":\"m\",\"file_size\":5000},"
                + "{\"file_id\":\"g\",\"file_size\":9000000}]").media())
                .isEqualTo(new TelegramUpdate.Media(MediaKind.IMAGE, "m", "image/jpeg", 5000L, null, null));
        assertThat(received("\"document\":{\"file_id\":\"d1\",\"mime_type\":\"image/png\",\"file_size\":20}").media())
                .isEqualTo(new TelegramUpdate.Media(MediaKind.IMAGE, "d1", "image/png", 20L, null, null));
        assertThat(received("\"document\":{\"file_id\":\"d2\",\"mime_type\":\"application/pdf\",\"file_name\":\"nota.pdf\"}").media())
                .isEqualTo(new TelegramUpdate.Media(MediaKind.DOCUMENT, "d2", "application/pdf", null, null, "nota.pdf"));
        assertThat(received("\"document\":{\"file_id\":\"d3\",\"mime_type\":\"application/zip\"}")).isNull();
        assertThat(received("\"video\":{\"file_id\":\"x\"}")).isNull();
    }

    @Test
    void downloadsUpToALimit() {
        telegram.files.put("f1", new byte[1000]);
        assertThat(client.download(TOKEN, "f1", 1000)).hasSize(1000);
        assertThat(client.download(TOKEN, "f1", 999)).isNull();
        assertThat(failure(() -> client.download(TOKEN, "none", 10)).code()).isEqualTo(404);
        telegram.failNext("getFile", 400, "Bad Request: file is too big", null);
        assertThat(failure(() -> client.download(TOKEN, "f1", 10))).hasMessageContaining("too big");
    }

    @Test
    void sendsVoiceAndAudio() {
        client.sendVoice(TOKEN, "7", "som".getBytes());
        client.sendAudio(TOKEN, "7", "som".getBytes());
        assertThat(telegram.uploads).containsExactly(new FakeTelegram.Uploaded("sendVoice", "7", "som"),
                new FakeTelegram.Uploaded("sendAudio", "7", "som"));
    }

    @Test
    void membership() {
        telegram.members.put("1", "\"member\"");
        telegram.members.put("2", "\"restricted\",\"is_member\":true");
        telegram.members.put("3", "\"restricted\",\"is_member\":false");

        assertThat(client.isMember(TOKEN, "-100", "1")).isTrue();
        assertThat(client.isMember(TOKEN, "-100", "2")).isTrue();
        assertThat(client.isMember(TOKEN, "-100", "3")).isFalse();
        assertThat(client.isMember(TOKEN, "-100", "4")).isFalse();
        telegram.failNext("getChatMember", 400, "Bad Request: user not found", null);
        assertThat(client.isMember(TOKEN, "-100", "5")).isFalse();
        telegram.failNext("getChatMember", 400, "Bad Request: chat not found", null);
        assertThat(failure(() -> client.isMember(TOKEN, "-100", "1"))).hasMessageContaining("chat not found");
    }

    @Test
    void failuresKeepTelegramsCodeAndWait() {
        telegram.failNext("sendMessage", 403, "Forbidden: bot was blocked by the user", null);
        TelegramException blocked = failure(() -> client.sendMessage(TOKEN, "7", "oi"));
        assertThat(blocked.code()).isEqualTo(403);
        assertThat(blocked).hasMessageContaining("blocked");

        telegram.failNext("sendMessage", 429, "Too Many Requests: retry after 3", 3);
        TelegramException busy = failure(() -> client.sendMessage(TOKEN, "7", "oi"));
        assertThat(busy.code()).isEqualTo(429);
        assertThat(busy.retryAfter()).isEqualTo(3);

        telegram.failNext("getUpdates", 409, "Conflict: terminated by other getUpdates request", null);
        assertThat(failure(() -> client.getUpdates(TOKEN, null, Duration.ZERO)).code()).isEqualTo(409);
        assertThat(failure(() -> client.getMe("1:errado")).invalidToken()).isTrue();
        assertThat(failure(() -> client.getMe("../x")).invalidToken()).isTrue();
    }

    @Test
    void noAnswerInTimeIsAFailureWithoutCode() throws Exception {
        try (java.net.ServerSocket silent = new java.net.ServerSocket(0)) {
            TelegramClient waiting = new TelegramClient("http://localhost:" + silent.getLocalPort(), Duration.ofMillis(200));
            TelegramException e = failure(() -> waiting.sendMessage(TOKEN, "7", "oi"));
            assertThat(e.code()).isZero();
            assertThat(e).hasMessageContaining("did not answer");
        }
    }

    @Test
    void theTokenNeverLeaks(CapturedOutput output) {
        telegram.failNext("getMe", 400, "Bad Request: /bot" + TOKEN + "/getMe", null);
        telegram.dropNext("getMe");
        TelegramClient offline = new TelegramClient("http://localhost:1");
        TelegramClient invalidUrl = new TelegramClient("http://bad host");

        for (TelegramClient each : List.of(client, client, offline, invalidUrl)) {
            TelegramException e = failure(() -> each.getMe(TOKEN));
            StringWriter trace = new StringWriter();
            e.printStackTrace(new PrintWriter(trace));
            assertThat(trace.toString()).doesNotContain(TOKEN);
        }
        // A path that does not form a valid URL
        assertThat(failure(() -> client.download(TOKEN, "a b", 10))).hasMessageNotContaining(TOKEN).hasNoCause();
        assertThat(failure(() -> client.download(TOKEN, "none", 10))).hasMessageNotContaining(TOKEN).hasNoCause();
        assertThat(failure(() -> offline.getMe(TOKEN)).code()).isZero();
        assertThat(output.getAll()).doesNotContain(TOKEN);
    }
}
