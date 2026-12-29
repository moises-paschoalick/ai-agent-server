package ai.agent.channels;

import ai.agent.channels.WebChatGuard.Caller;
import ai.agent.errors.ApiException;
import ai.agent.memory.ConversationStore;
import ai.agent.security.SecretCipher;
import ai.agent.security.TrustedProxies;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** How long the token of a visitor lasts: 24 h without use, 7 days at most. */
class WebChatTokenTest {

    private static final Caller CALLER = new Caller("203.0.113.9", "https://chat.example", null, null, "chat.example");
    private static final String ID = "chn_w";

    private final Clock clock = mock(Clock.class);
    private final ChannelStore store = mock(ChannelStore.class);
    private final SecretCipher cipher = mock(SecretCipher.class);
    private Instant now = Instant.parse("2026-12-01T12:00:00Z");
    private WebChatService chat;

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenAnswer(i -> now);
        when(clock.millis()).thenAnswer(i -> now.toEpochMilli());
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(cipher.encrypt(anyString(), anyString())).thenAnswer(i -> i.getArgument(0) + "#" + i.getArgument(1));
        when(cipher.decrypt(anyString(), anyString())).thenAnswer(i -> i.<String>getArgument(1).substring(i.<String>getArgument(0).length() + 1));
        when(store.channel(ID)).thenReturn(Optional.of(new Channel(ID, 1, "Web", 0, null, null, "asst_1", null, "r", "f", true, false,
                MediaSettings.NONE, true, ChannelType.WEB, null, new WebSettings(null, List.of(), false, List.of(), false, null, null, null))));
        chat = new WebChatService(store, mock(ChannelProcessor.class), mock(ConversationStore.class), cipher,
                new WebChatGuard(TrustedProxies.DEFAULT), new WebChatLimiter(clock, 10, 30, 1000, 20), clock,
                Duration.ofHours(24), Duration.ofDays(7));
    }

    private void refused(String token) {
        assertThatThrownBy(() -> chat.history(ID, token, CALLER)).isInstanceOf(ApiException.class).hasMessageContaining("X-Visitor-Token");
        assertThatThrownBy(() -> chat.renew(ID, token)).isInstanceOf(ApiException.class);
    }

    @Test
    void expiresADayAfterItsLastUse() {
        String token = chat.createVisitor(ID, CALLER).token();
        now = now.plus(Duration.ofHours(23));
        String renewed = chat.renew(ID, token);
        now = now.plus(Duration.ofHours(23));

        refused(token);
        assertThat(chat.history(ID, renewed, CALLER).messages()).isEmpty();
        now = now.plus(Duration.ofHours(2));
        refused(renewed);
    }

    @Test
    void endsAfterSevenDaysEvenInUse() {
        WebChatService.Visitor visitor = chat.createVisitor(ID, CALLER);
        String token = visitor.token();
        for (int day = 0; day < 7; day++) {
            now = now.plus(Duration.ofHours(24));
            token = chat.renew(ID, token);
            assertThat(token).contains(visitor.id());
        }
        now = now.plusSeconds(1);
        refused(token);
    }

    @Test
    void refusesTheFormatsOfPreviousVersions() {
        refused("web:" + ID + "#vis_1");
        refused("web:" + ID + "#vis_1|" + now.getEpochSecond());
        refused("web:" + ID + "#vis_1|x|y");
        refused(" ");
    }
}
