package ai.agent.channels;

import ai.agent.errors.RateLimitedException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebChatLimiterTest {

    /** A clock moved by the test. */
    private static final class Ticking extends Clock {
        Instant now = Instant.parse("2026-12-18T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final Ticking clock = new Ticking();
    private final WebChatLimiter limiter = new WebChatLimiter(clock, 2, 3, 100, 2);

    private static Channel channel(Integer perMinute, Integer perHour, Integer perDay) {
        return new Channel("chn_w", 1, "Web", 0, null, null, "asst_1", null, "r", "f", true, false, MediaSettings.NONE, true, ChannelType.WEB, null,
                new WebSettings(null, List.of(), false, List.of(), false, perMinute, perHour, perDay));
    }

    @Test
    void perIpPerMinuteWithRetryAfter() {
        Channel c = channel(null, null, null);
        limiter.message(c, "vis_1", "1.1.1.1");
        clock.now = clock.now.plusSeconds(20);
        limiter.message(c, "vis_2", "1.1.1.1");

        assertThatThrownBy(() -> limiter.message(c, "vis_3", "1.1.1.1"))
                .isInstanceOfSatisfying(RateLimitedException.class, e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(40));
        limiter.message(c, "vis_3", "2.2.2.2"); // another network

        clock.now = clock.now.plusSeconds(41);
        limiter.message(c, "vis_3", "1.1.1.1"); // the first one left the window
    }

    @Test
    void perVisitorPerHourAndTheChannelsOwnLimits() {
        Channel c = channel(100, 1, null);
        limiter.message(c, "vis_1", "1.1.1.1");

        assertThatThrownBy(() -> limiter.message(c, "vis_1", "2.2.2.2")).isInstanceOf(RateLimitedException.class);
        limiter.message(c, "vis_2", "1.1.1.1");
    }

    @Test
    void perChannelPerDay() {
        Channel c = channel(100, 100, 2);
        limiter.message(c, "vis_1", "1.1.1.1");
        limiter.message(c, "vis_2", "2.2.2.2");

        assertThatThrownBy(() -> limiter.message(c, "vis_3", "3.3.3.3")).hasMessageContaining("limit for today");
    }

    @Test
    void refusedRequestsDoNotUseTheQuota() {
        Channel c = channel(1, 100, 100);
        limiter.message(c, "vis_1", "1.1.1.1");
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> limiter.message(c, "vis_1", "1.1.1.1")).isInstanceOf(RateLimitedException.class);
        }
        clock.now = clock.now.plus(Duration.ofMinutes(1));

        limiter.message(c, "vis_1", "1.1.1.1"); // the 5 refusals did not count for the visitor's hour
    }

    @Test
    void newVisitorsPerIpAndCleanup() {
        Channel c = channel(null, null, null);
        limiter.visitor(c, "1.1.1.1");
        limiter.visitor(c, "1.1.1.1");
        assertThatThrownBy(() -> limiter.visitor(c, "1.1.1.1")).isInstanceOf(RateLimitedException.class);

        clock.now = clock.now.plus(Duration.ofDays(1)).plusSeconds(1);
        limiter.cleanup();
        assertThat(limiter.size()).isZero();
    }
}
