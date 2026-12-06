package ai.agent.channels;

import ai.agent.channels.telegram.TelegramClient;
import ai.agent.channels.telegram.TelegramException;
import ai.agent.support.FakeTelegram;
import ai.agent.support.MutableClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static ai.agent.support.FakeTelegram.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GroupAccessTest {

    private final FakeTelegram telegram = new FakeTelegram();
    private final MutableClock clock = new MutableClock();
    private final GroupAccess access = new GroupAccess(new TelegramClient(telegram.url()), clock);
    private final Channel channel = ChannelStoreContract.channel("chn_1", 10);

    @AfterEach
    void close() {
        telegram.close();
    }

    @Test
    void aMemberIsRememberedForTenMinutes() {
        telegram.members.put("1", "\"member\"");
        assertThat(access.allowed(channel, TOKEN, "1")).isTrue();
        telegram.members.remove("1");

        clock.advance(Duration.ofMinutes(9));
        assertThat(access.allowed(channel, TOKEN, "1")).isTrue();
        assertThat(telegram.count("getChatMember")).isEqualTo(1);
        clock.advance(Duration.ofMinutes(1));
        assertThat(access.allowed(channel, TOKEN, "1")).isFalse();
    }

    @Test
    void whoJustJoinedIsAnsweredAtOnce() {
        assertThat(access.allowed(channel, TOKEN, "1")).isFalse();
        telegram.members.put("1", "\"restricted\",\"is_member\":true");
        assertThat(access.allowed(channel, TOKEN, "1")).isTrue();
    }

    @Test
    void withoutAGroupNobodyIsChecked() {
        assertThat(access.allowed(channel.withRequiredGroupId(null), TOKEN, "1")).isTrue();
        assertThat(telegram.calls).isEmpty();
    }

    @Test
    void aRefusedCheckIsAFailure() {
        telegram.failNext("getChatMember", 400, "Bad Request: chat not found", null);
        assertThatThrownBy(() -> access.allowed(channel, TOKEN, "1")).isInstanceOf(TelegramException.class);
    }
}
