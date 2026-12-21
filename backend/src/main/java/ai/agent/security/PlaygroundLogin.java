package ai.agent.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The playground's login page, on when FRONTEND_USER and FRONTEND_PASSWORD are set. A right password gives a session
 * cookie: its expiry signed with HMAC-SHA256 under a key drawn at each start, so a restart ends every session. The
 * front's nginx asks GET /playground/session before each page and /api call. Failed attempts are limited per client.
 */
@Slf4j
@Component
public class PlaygroundLogin {

    public static final String COOKIE = "agent_session";
    static final Duration SESSION = Duration.ofDays(7);
    static final int MAX_FAILURES = 10;
    static final Duration FAILURE_WINDOW = Duration.ofMinutes(15);
    /** Bounds the memory of failures when many addresses try. */
    private static final int MAX_CLIENTS = 10_000;

    private final String user;
    private final byte[] userDigest;
    private final byte[] passwordDigest;
    private final byte[] secret = new byte[32];
    private final Clock clock;
    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    @Autowired
    public PlaygroundLogin(@Value("${agent.playground.user:}") String user,
                           @Value("${agent.playground.password:}") String password) {
        this(user, password, Clock.systemUTC());
    }

    PlaygroundLogin(String user, String password, Clock clock) {
        boolean on = user != null && !user.isBlank() && password != null && !password.isEmpty();
        this.user = on ? user.strip() : null;
        this.userDigest = on ? sha256(this.user) : null;
        this.passwordDigest = on ? sha256(password) : null;
        this.clock = clock;
        new SecureRandom().nextBytes(secret);
    }

    public boolean enabled() {
        return user != null;
    }

    public String user() {
        return user;
    }

    /** False also while the client is over the failure limit; see {@link #locked}. */
    public boolean check(String client, String username, String password) {
        if (!enabled() || username == null || password == null) {
            return false;
        }
        // digests have the same length, so the comparison takes the same time for any input
        boolean ok = MessageDigest.isEqual(userDigest, sha256(username.strip()))
                & MessageDigest.isEqual(passwordDigest, sha256(password));
        if (ok) {
            failures.remove(client);
        } else {
            recordFailure(client);
        }
        return ok;
    }

    public boolean locked(String client) {
        Deque<Instant> recent = failures.get(client);
        if (recent == null) {
            return false;
        }
        synchronized (recent) {
            prune(recent);
            return recent.size() >= MAX_FAILURES;
        }
    }

    /** "expiry.signature", for the cookie. */
    public String issue() {
        long expires = clock.instant().plus(SESSION).getEpochSecond();
        return expires + "." + sign(expires);
    }

    public boolean valid(String token) {
        if (!enabled() || token == null) {
            return false;
        }
        int dot = token.indexOf('.');
        if (dot <= 0) {
            return false;
        }
        long expires;
        try {
            expires = Long.parseLong(token.substring(0, dot));
        } catch (NumberFormatException e) {
            return false;
        }
        boolean signed = MessageDigest.isEqual(sign(expires).getBytes(StandardCharsets.US_ASCII),
                token.substring(dot + 1).getBytes(StandardCharsets.US_ASCII));
        return signed && clock.instant().getEpochSecond() < expires;
    }

    private void recordFailure(String client) {
        if (failures.size() >= MAX_CLIENTS && !failures.containsKey(client)) {
            failures.values().removeIf(d -> {
                synchronized (d) {
                    prune(d);
                    return d.isEmpty();
                }
            });
        }
        Deque<Instant> recent = failures.computeIfAbsent(client, c -> new ArrayDeque<>());
        synchronized (recent) {
            prune(recent);
            recent.addLast(clock.instant());
        }
        log.info("Failed playground login from {}", client);
    }

    private void prune(Deque<Instant> recent) {
        Instant since = clock.instant().minus(FAILURE_WINDOW);
        while (!recent.isEmpty() && recent.peekFirst().isBefore(since)) {
            recent.removeFirst();
        }
    }

    private String sign(long expires) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] sig = mac.doFinal((user + "\n" + expires).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(sig);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
