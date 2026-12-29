package ai.agent.channels;

import ai.agent.channels.ChannelTransport.Busy;
import ai.agent.channels.telegram.TelegramClient;
import ai.agent.media.MediaKind;
import ai.agent.support.FakeTelegram;
import ai.agent.support.FakeTelegram.Sent;
import ai.agent.support.FakeTelegram.Uploaded;
import ai.agent.support.MutableClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static ai.agent.support.FakeTelegram.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class TelegramTransportTest {

    private final FakeTelegram telegram = new FakeTelegram();
    private final TelegramClient client = new TelegramClient(telegram.url());
    private final TelegramTransport transport = new TelegramTransport(client, new GroupAccess(client, new MutableClock()));
    private final Channel channel = ChannelStoreContract.channel("chn_1", 10);
    private final ChannelMessage message = ChannelMessage.received("chm_1", channel, 1, "7", "Ana", "oi", null, 100);

    @AfterEach
    void close() {
        telegram.close();
    }

    private void send(FormattedText part) throws InterruptedException {
        transport.send(channel, TOKEN, message, part, 0);
    }

    private TransportException failure(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        TransportException e = catchThrowableOfType(TransportException.class, call);
        assertThat(e).isNotNull();
        return e;
    }

    @Test
    void accessFollowsTheRequiredGroup() {
        assertThat(transport.allowed(channel, TOKEN, "7")).isFalse();
        telegram.members.put("7", "\"member\"");
        assertThat(transport.allowed(channel, TOKEN, "7")).isTrue();
        assertThat(transport.allowed(channel.withRequiredGroupId(null), TOKEN, "8")).isTrue();

        telegram.failNext("getChatMember", 400, "Bad Request: chat not found", null);
        assertThat(failure(() -> transport.allowed(channel, TOKEN, "8")))
                .hasMessage("Could not check the required group: Bad Request: chat not found");
    }

    @Test
    void busyShowsTheActionToTheContact() {
        transport.busy(channel, TOKEN, message, Busy.TYPING);
        transport.busy(channel, TOKEN, message, Busy.RECORDING);

        assertThat(telegram.calls).extracting(c -> c.body().path("chat_id").asString() + " " + c.body().path("action").asString())
                .containsExactly("7 typing", "7 record_voice");
        assertThat(transport.busyEvery()).isEqualTo(Duration.ofSeconds(4));
    }

    @Test
    void partsFitInAMessageAndOnlyAnswersAreFormatted() {
        assertThat(transport.parts("**oi**", false)).containsExactly(FormattedText.plain("**oi**"));
        FormattedText formatted = transport.parts("**oi**", true).getFirst();
        assertThat(formatted.text()).isEqualTo("oi");
        assertThat(formatted.entities()).extracting(TelegramClient.Entity::type).containsExactly("bold");

        List<FormattedText> parts = transport.parts("a".repeat(9000), true);
        assertThat(parts).extracting(p -> p.text().length()).containsExactly(4096, 4096, 808);
    }

    @Test
    void aRefusedFormattingIsSentAsPlainText() throws Exception {
        telegram.failNext("sendMessage", 400, "Bad Request: entity", null);
        telegram.failNext("sendMessage", 429, "Too Many Requests", 0);
        send(transport.parts("**oi**", true).getFirst());

        assertThat(telegram.sent).containsExactly(new Sent("7", "oi"));
        // The wait is for the plain text: the refused formatting is not tried again
        assertThat(telegram.calls).extracting(c -> c.body().has("entities")).containsExactly(true, false, false);
    }

    @Test
    void aRefusedPlainTextIsAFailure() {
        telegram.failNext("sendMessage", 400, "Bad Request: chat not found", null);
        TransportException e = failure(() -> send(FormattedText.plain("oi")));
        assertThat(e.code()).isEqualTo(400);
        assertThat(e.permanent()).isTrue();
        assertThat(telegram.count("sendMessage")).isEqualTo(1);
    }

    @Test
    void onlyARefusalWithAWaitIsRepeatedAndAFewTimes() throws Exception {
        telegram.failNext("sendMessage", 429, "Too Many Requests", 0);
        send(FormattedText.plain("oi"));
        assertThat(telegram.sent).hasSize(1);

        telegram.calls.clear();
        telegram.failNext("sendMessage", 429, "Too Many Requests", null);
        assertThat(failure(() -> send(FormattedText.plain("oi"))).permanent()).isTrue();
        assertThat(telegram.count("sendMessage")).isEqualTo(1);

        // It may have been delivered
        telegram.calls.clear();
        telegram.dropNext("sendMessage");
        assertThat(failure(() -> send(FormattedText.plain("oi"))).code()).isZero();

        telegram.calls.clear();
        for (int i = 0; i < 4; i++) {
            telegram.failNext("sendMessage", 429, "Too Many Requests", 0);
        }
        assertThat(failure(() -> send(FormattedText.plain("oi"))).retryAfter()).isZero();
        assertThat(telegram.count("sendMessage")).isEqualTo(4);
    }

    @Test
    void aRefusedVoiceMessageIsSentAsAudio() throws Exception {
        transport.sendAudio(channel, TOKEN, message, "som".getBytes());
        telegram.failNext("sendVoice", 400, "Bad Request: VOICE_MESSAGES_FORBIDDEN", null);
        transport.sendAudio(channel, TOKEN, message, "som".getBytes());
        assertThat(telegram.uploads).containsExactly(new Uploaded("sendVoice", "7", "som"), new Uploaded("sendAudio", "7", "som"));

        telegram.failNext("sendVoice", 403, "Forbidden: bot was blocked by the user", null);
        assertThat(failure(() -> transport.sendAudio(channel, TOKEN, message, "som".getBytes())).code()).isEqualTo(403);
        assertThat(telegram.uploads).hasSize(2);
    }

    @Test
    void downloadsUpToALimit() {
        telegram.files.put("f1", new byte[100]);
        ChannelMessage.Media file = new ChannelMessage.Media(MediaKind.AUDIO, "f1", "audio/ogg", null, 4, null);
        assertThat(transport.download(channel, TOKEN, file, 100)).hasSize(100);
        assertThat(transport.download(channel, TOKEN, file, 99)).isNull();
        telegram.files.clear();
        assertThat(failure(() -> transport.download(channel, TOKEN, file, 100)).code()).isEqualTo(404);
    }
}
