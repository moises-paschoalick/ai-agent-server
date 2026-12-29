package ai.agent.channels.whatsapp;

import ai.agent.support.FakeWhatsApp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Duration;

import static ai.agent.support.FakeWhatsApp.PHONE_ID;
import static ai.agent.support.FakeWhatsApp.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class WhatsAppClientTest {

    private final FakeWhatsApp meta = new FakeWhatsApp();
    private final WhatsAppClient client = new WhatsAppClient(meta.url() + "/", "v27.0");

    @AfterEach
    void close() {
        meta.close();
    }

    private static WhatsAppException failure(Runnable call) {
        WhatsAppException e = catchThrowableOfType(WhatsAppException.class, call::run);
        assertThat(e).isNotNull().hasNoCause();
        assertThat(e).hasMessageNotContaining(TOKEN);
        return e;
    }

    @Test
    void readsTheNumberInTheConfiguredVersion() {
        assertThat(client.number(TOKEN, PHONE_ID)).isEqualTo(new WhatsAppClient.Number("+55 11 90000-0000", "Loja Teste"));
        assertThat(meta.calls.getFirst().path()).isEqualTo("/v27.0/" + PHONE_ID + "?fields=display_phone_number,verified_name");
        assertThat(failure(() -> client.number("outro", PHONE_ID)).invalidToken()).isTrue();
        assertThat(failure(() -> client.number("com\nquebra", PHONE_ID)).invalidToken()).isTrue();
        assertThat(failure(() -> client.number(TOKEN, "999")).unknownObject()).isTrue();
    }

    @Test
    void sendsATextAsAReply() {
        client.sendText(TOKEN, PHONE_ID, "5511900000001", "oi", "wamid.1", "chm_1/0");
        client.sendText(TOKEN, PHONE_ID, "5511900000001", "oi", null, "chm_1/0");

        JsonNode first = meta.bodies("text").getFirst();
        assertThat(first.path("messaging_product").asString()).isEqualTo("whatsapp");
        assertThat(first.path("recipient_type").asString()).isEqualTo("individual");
        assertThat(first.path("to").asString()).isEqualTo("5511900000001");
        assertThat(first.has("recipient")).isFalse();
        assertThat(first.path("context").path("message_id").asString()).isEqualTo("wamid.1");
        assertThat(meta.bodies("text").getLast().has("context")).isFalse();
    }

    @Test
    void whoHidesTheNumberIsAnsweredByTheirId() {
        client.sendText(TOKEN, PHONE_ID, "BR.13491208655302741918", "oi", null, "chm_1/0");
        assertThat(meta.bodies("text").getFirst().path("recipient").asString()).isEqualTo("BR.13491208655302741918");
        assertThat(meta.bodies("text").getFirst().has("to")).isFalse();
    }

    @Test
    void marksAsReadWithAndWithoutTyping() {
        client.markRead(TOKEN, PHONE_ID, "wamid.1", true);
        client.markRead(TOKEN, PHONE_ID, "wamid.1", false);
        assertThat(meta.bodies("read").getFirst().path("typing_indicator").path("type").asString()).isEqualTo("text");
        assertThat(meta.bodies("read").getLast().has("typing_indicator")).isFalse();
        assertThat(meta.bodies("read").getLast().path("message_id").asString()).isEqualTo("wamid.1");
    }

    @Test
    void uploadsAndSendsAnAudio() {
        String id = client.uploadAudio(TOKEN, PHONE_ID, "som".getBytes());
        client.sendAudio(TOKEN, PHONE_ID, "5511900000001", id, "chm_1/audio");
        assertThat(meta.bodies("upload").getFirst().path("raw").asString()).contains("name=\"messaging_product\"\r\n\r\nwhatsapp\r\n")
                .contains("Content-Type: audio/mpeg\r\n\r\nsom\r\n");
        assertThat(meta.bodies("audio").getFirst().path("audio").path("id").asString()).isEqualTo("media-1");
    }

    @Test
    void downloadsUpToALimit() {
        meta.files.put("m1", new byte[1000]);
        assertThat(client.download(TOKEN, PHONE_ID, "m1", 1000)).hasSize(1000);
        assertThat(client.download(TOKEN, PHONE_ID, "m1", 999)).isNull();
        assertThat(failure(() -> client.download(TOKEN, PHONE_ID, "none", 10)).code()).isEqualTo(100);
        meta.failNext("download", 404, 0, "", null);
        assertThat(failure(() -> client.download(TOKEN, PHONE_ID, "m1", 1000)).code()).isEqualTo(404);
    }

    @Test
    void failuresSayWhetherRepeatingMayHelp() {
        meta.failNext("text", 400, 131047, "Re-engagement message", null);
        WhatsAppException closed = failure(() -> client.sendText(TOKEN, PHONE_ID, "55", "oi", null, "chm_1/0"));
        assertThat(closed.temporary()).isFalse();
        assertThat(closed).hasMessageContaining("24 hours").hasMessageContaining("131047");

        meta.failNext("text", 400, 130429, "Rate limit hit", null);
        assertThat(failure(() -> client.sendText(TOKEN, PHONE_ID, "55", "oi", null, "chm_1/0")).temporary()).isTrue();
        meta.failNext("text", 429, 4, "Too many calls", 3);
        assertThat(failure(() -> client.sendText(TOKEN, PHONE_ID, "55", "oi", null, "chm_1/0")).retryAfter()).isEqualTo(3);
        meta.failNext("text", 500, 131000, "Something went wrong with " + TOKEN, null);
        assertThat(failure(() -> client.sendText(TOKEN, PHONE_ID, "55", "oi", null, "chm_1/0")).temporary()).isTrue();
    }

    @Test
    void noAnswerInTimeIsNotRepeated() throws Exception {
        try (java.net.ServerSocket silent = new java.net.ServerSocket(0)) {
            WhatsAppClient waiting = new WhatsAppClient("http://localhost:" + silent.getLocalPort(), "v27.0", Duration.ofMillis(200));
            WhatsAppException e = failure(() -> waiting.sendText(TOKEN, PHONE_ID, "55", "oi", null, "chm_1/0"));
            assertThat(e.code()).isZero();
            assertThat(e.temporary()).isFalse();
        }
        assertThat(failure(() -> new WhatsAppClient("http://bad host", "v27.0").number(TOKEN, PHONE_ID))).hasMessageContaining("AGENT_WHATSAPP_API_URL");
    }
}
