package ai.agent.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class PlaygroundLoginTest {

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-21T12:00:00Z"));
    private final Clock clock = new Clock() {
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };

    @Test
    void offWithoutUserOrPassword() {
        assertThat(new PlaygroundLogin("", "secret", clock).enabled()).isFalse();
        assertThat(new PlaygroundLogin("admin", "", clock).enabled()).isFalse();
        PlaygroundLogin off = new PlaygroundLogin(null, null, clock);
        assertThat(off.check("1.2.3.4", "admin", "x")).isFalse();
        assertThat(off.valid("123.abc")).isFalse();
    }

    @Test
    void checksUserAndPassword() {
        PlaygroundLogin login = new PlaygroundLogin("admin", "s3cret-pass", clock);
        assertThat(login.check("c", "admin", "s3cret-pass")).isTrue();
        assertThat(login.check("c", " admin ", "s3cret-pass")).isTrue();
        assertThat(login.check("c", "admin", "wrong")).isFalse();
        assertThat(login.check("c", "other", "s3cret-pass")).isFalse();
        assertThat(login.check("c", null, null)).isFalse();
    }

    @Test
    void sessionIsSignedAndExpires() {
        PlaygroundLogin login = new PlaygroundLogin("admin", "s3cret-pass", clock);
        String token = login.issue();
        assertThat(login.valid(token)).isTrue();

        String expiry = token.substring(0, token.indexOf('.'));
        String forged = (Long.parseLong(expiry) + 3600) + token.substring(token.indexOf('.'));
        assertThat(login.valid(forged)).isFalse();
        assertThat(login.valid("garbage")).isFalse();
        assertThat(login.valid(".x")).isFalse();
        assertThat(login.valid("abc.def")).isFalse();
        // another start draws another key: old sessions end
        assertThat(new PlaygroundLogin("admin", "s3cret-pass", clock).valid(token)).isFalse();

        now.set(now.get().plus(PlaygroundLogin.SESSION).plusSeconds(1));
        assertThat(login.valid(token)).isFalse();
    }

    @Test
    void locksAClientAfterTooManyFailuresForAWhile() {
        PlaygroundLogin login = new PlaygroundLogin("admin", "s3cret-pass", clock);
        for (int i = 0; i < PlaygroundLogin.MAX_FAILURES; i++) {
            assertThat(login.locked("a")).isFalse();
            login.check("a", "admin", "wrong");
        }
        assertThat(login.locked("a")).isTrue();
        assertThat(login.locked("b")).isFalse();

        now.set(now.get().plus(PlaygroundLogin.FAILURE_WINDOW).plusSeconds(1));
        assertThat(login.locked("a")).isFalse();
    }

    @Test
    void aRightPasswordClearsTheFailures() {
        PlaygroundLogin login = new PlaygroundLogin("admin", "s3cret-pass", clock);
        for (int i = 0; i < PlaygroundLogin.MAX_FAILURES - 1; i++) {
            login.check("a", "admin", "wrong");
        }
        login.check("a", "admin", "s3cret-pass");
        login.check("a", "admin", "wrong");
        assertThat(login.locked("a")).isFalse();
    }
}
