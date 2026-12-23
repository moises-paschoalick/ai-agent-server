package ai.agent.security;

import ai.agent.audit.AuditContext;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/**
 * API keys accepted by this server: the keys of external clients ({@code agent.api-keys}, comma-separated) and the
 * playground key, which the front's proxy sends. The playground key is {@code AGENT_API_KEY} or, without it, a key
 * generated once and kept in {@code AGENT_PLAYGROUND_KEY_FILE} (default: playground.key in the data directory), which
 * the front reads. Independent from the LLM provider keys. With no key at all the server stays up but rejects every
 * protected route.
 */
@Slf4j
@Component
public class ApiKeys {

    static final String PLAYGROUND_FILE = "playground.key";
    /** Shortest key accepted: a short key can be guessed, since nothing limits the attempts. */
    static final int MIN_LENGTH = 24;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final List<byte[]> keys;
    /** The playground key, or null; also in {@link #keys}. */
    private final byte[] playground;
    /** {@link AuditContext#hash} of the playground key, or null. */
    private final String playgroundHash;

    /** Only the keys of external clients, without a playground key. */
    public ApiKeys(String configured) {
        this(configured, null);
    }

    @Autowired
    public ApiKeys(@Value("${agent.api-keys:}") String configured,
                   @Value("${agent.api-key:}") String playgroundKey,
                   @Value("${agent.playground-key-file:}") String playgroundKeyFile,
                   @Value("${agent.data-dir:./data}") String dataDir) {
        this(configured, playground(playgroundKey, playgroundKeyFile, dataDir));
    }

    private ApiKeys(String configured, String playground) {
        List<String> clients = Arrays.stream(configured == null ? new String[0] : configured.split(","))
                .map(String::strip)
                .filter(k -> !k.isEmpty())
                .toList();
        for (int i = 0; i < clients.size(); i++) {
            requireLength(clients.get(i), "AGENT_API_KEYS (key " + (i + 1) + " of " + clients.size() + ")");
        }
        List<byte[]> all = new ArrayList<>(clients.stream().map(k -> k.getBytes(StandardCharsets.UTF_8)).toList());
        this.playground = playground == null ? null : playground.getBytes(StandardCharsets.UTF_8);
        this.playgroundHash = playground == null ? null : AuditContext.hash(playground);
        if (this.playground != null) {
            all.add(this.playground);
        }
        this.keys = List.copyOf(all);
        if (keys.isEmpty()) {
            log.warn("No API keys (AGENT_API_KEYS and AGENT_API_KEY are empty, and no playground key file): "
                    + "every protected route will answer 401");
        }
    }

    /** AGENT_API_KEY, else the key file, created when missing; null when the file cannot be written. */
    private static String playground(String fromVariable, String keyFile, String dataDir) {
        if (fromVariable != null && !fromVariable.isBlank()) {
            return requireLength(fromVariable.strip(), "AGENT_API_KEY");
        }
        Path file = keyFile == null || keyFile.isBlank() ? Path.of(dataDir, PLAYGROUND_FILE) : Path.of(keyFile.strip());
        try {
            return KeyFile.readOrCreate(file, ApiKeys::generate, ApiKeys::validPlaygroundKey);
        } catch (UncheckedIOException e) {
            log.warn("Could not write the playground key to {} ({}): set AGENT_API_KEY, with the same value on the "
                    + "backend and on the front", file, e.getCause().getMessage());
            return null;
        }
    }

    /** Stops the startup on a short key, without showing it. */
    private static String requireLength(String key, String where) {
        if (key.length() < MIN_LENGTH) {
            throw new IllegalStateException(where + " has " + key.length() + " characters; each key needs at least "
                    + MIN_LENGTH + ". Create one with: openssl rand -hex 24");
        }
        return key;
    }

    /** 256 random bits, URL-safe so it fits in a header and in nginx's configuration. */
    private static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static boolean validPlaygroundKey(String value) {
        return value.length() >= 24 && value.chars().noneMatch(Character::isWhitespace);
    }

    public boolean isEmpty() {
        return keys.isEmpty();
    }

    /** Constant-time comparison against every key, without stopping at the first match. */
    public boolean matches(String candidate) {
        if (candidate == null) {
            return false;
        }
        byte[] bytes = candidate.getBytes(StandardCharsets.UTF_8);
        boolean match = false;
        for (byte[] key : keys) {
            match |= MessageDigest.isEqual(key, bytes);
        }
        return match;
    }

    /** Whether the key is the playground key: the one the front's proxy adds to every /api call. */
    public boolean isPlayground(String candidate) {
        return playground != null && candidate != null
                && MessageDigest.isEqual(playground, candidate.getBytes(StandardCharsets.UTF_8));
    }

    /** Whether a caller hash ({@link AuditContext#hash}) is the playground key's: the run came from the screen. */
    public boolean isPlaygroundCaller(String callerHash) {
        return playgroundHash != null && callerHash != null
                && MessageDigest.isEqual(playgroundHash.getBytes(StandardCharsets.UTF_8), callerHash.getBytes(StandardCharsets.UTF_8));
    }

    /** First 5 characters + "***" + last 3; only "***" for keys of 8 characters or fewer. */
    public static String mask(String key) {
        if (key == null || key.length() <= 8) {
            return "***";
        }
        return key.substring(0, 5) + "***" + key.substring(key.length() - 3);
    }
}
