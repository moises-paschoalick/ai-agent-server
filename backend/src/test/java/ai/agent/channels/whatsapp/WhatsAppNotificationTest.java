package ai.agent.channels.whatsapp;

import ai.agent.channels.ChannelMessage.Media;
import ai.agent.channels.whatsapp.WhatsAppNotification.Message;
import ai.agent.media.MediaKind;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static ai.agent.support.FakeWhatsApp.envelope;
import static ai.agent.support.FakeWhatsApp.notification;
import static ai.agent.support.FakeWhatsApp.text;
import static org.assertj.core.api.Assertions.assertThat;

class WhatsAppNotificationTest {

    private static List<Message> messages(String json) {
        return WhatsAppNotification.parse(JsonMapper.builder().build().readTree(json)).getFirst().messages();
    }

    private static Message received(String fields) {
        return messages(notification("1", "wamid.1", "5511900000001", fields)).stream().findFirst().orElse(null);
    }

    @Test
    void textAndMedia() {
        assertThat(received(text("oi"))).isEqualTo(new Message("wamid.1", "5511900000001", "Ana", "oi", null));
        assertThat(received("\"type\":\"audio\",\"audio\":{\"id\":\"a1\",\"mime_type\":\"audio/ogg; codecs=opus\",\"voice\":true}").media())
                .isEqualTo(new Media(MediaKind.AUDIO, "a1", "audio/ogg", null, null, null));
        Message image = received("\"type\":\"image\",\"image\":{\"id\":\"i1\",\"mime_type\":\"image/png\",\"caption\":\" veja \"}");
        assertThat(image.text()).isEqualTo("veja");
        assertThat(image.media()).isEqualTo(new Media(MediaKind.IMAGE, "i1", "image/png", null, null, null));
        assertThat(received("\"type\":\"document\",\"document\":{\"id\":\"d1\",\"mime_type\":\"application/pdf\",\"filename\":\"nota.pdf\"}").media())
                .isEqualTo(new Media(MediaKind.DOCUMENT, "d1", "application/pdf", null, null, "nota.pdf"));
    }

    @Test
    void whatAChannelDoesNotAnswerIsLeftOut() {
        assertThat(received("\"type\":\"document\",\"document\":{\"id\":\"d1\",\"mime_type\":\"application/zip\"}")).isNull();
        assertThat(received("\"type\":\"location\",\"location\":{\"latitude\":1}")).isNull();
        assertThat(received("\"type\":\"sticker\",\"sticker\":{\"id\":\"s1\"}")).isNull();
        assertThat(received("\"group_id\":\"g1\"," + text("oi"))).isNull();
        assertThat(messages(envelope("1", "\"statuses\":[{\"id\":\"wamid.2\",\"status\":\"delivered\"}]"))).isEmpty();
    }

    /** Meta leaves out from and wa_id when the person has a username and does not share the number. */
    @Test
    void whoHidesTheNumberHasOnlyTheBusinessScopedId() {
        String json = envelope("1", "\"contacts\":[{\"profile\":{\"name\":\"\",\"username\":\"bia\"},\"user_id\":\"BR.13491208655302741918\"}],"
                + "\"messages\":[{\"from_user_id\":\"BR.13491208655302741918\",\"id\":\"wamid.1\"," + text("oi") + "}]");
        assertThat(messages(json)).containsExactly(new Message("wamid.1", "BR.13491208655302741918", "bia", "oi", null));
    }

    @Test
    void anythingElseIsEmpty() {
        assertThat(WhatsAppNotification.parse(JsonMapper.builder().build().readTree("[]"))).isEmpty();
        assertThat(WhatsAppNotification.parse(JsonMapper.builder().build().readTree("{\"entry\":[{\"changes\":[{\"field\":\"account_update\"}]}]}"))).isEmpty();
    }
}
