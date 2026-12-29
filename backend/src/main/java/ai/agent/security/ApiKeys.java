package ai.agent.security;

import ai.agent.audit.AuditContext;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/**
 * API keys accepted by this server: the keys of external clients ({@code agent.api-keys}, comma-separated) and, when
 * {@code agent.playground-key.generate} is on, the playground key the front's proxy sends: generated once and kept in
 * {@code AGENT_PLAYGROUND_KEY_FILE} (default: playground.key in the data directory), which the front reads. No
 * variable adds an accepted key: a front in another service sends one of {@code AGENT_API_KEYS}, and
 * {@code AGENT_PLAYGROUND_KEY} only marks which one, so the screen's runs and the Settings key still know it is the
 * playground. Independent from the LLM provider keys. With no key at all the server stays up but rejects every protected route.
 */
@Slf4j
@Component
public class ApiKeys {

    static final String PLAYGROUND_FILE = "playground.key";
    /** Shortest key accepted: a short key can be guessed, since nothing limits the attempts. */
    static final int MIN_LENGTH = 24;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final List<byte[]> keys;
    /** The playground keys (the generated one, the marked one of the list), maybe none; all in {@link #keys}. */
    private final List<byte[]> playground;
    /** {@link AuditContext#hash} of each playground key. */
    private final List<String> playgroundHashes;

    /** Only the keys of external clients, without a playground key. */
    public ApiKeys(String configured) {
        this(configured, null, null);
    }

    @Autowired
    public ApiKeys(@Value("${agent.api-keys:}") String configured,
                   @Value("${agent.playground-key.generate:true}") boolean generate,
                   @Value("${AGENT_PLAYGROUND_KEY:}") String marked,
                   @Value("${AGENT_API_KEY:}") String oldVariable,
                   @Value("${agent.playground-key-file:}") String playgroundKeyFile,
                   @Value("${agent.data-dir:./data}") String dataDir) {
        this(configured, playground(generate, oldVariable, playgroundKeyFile, dataDir), marked);
    }

    private ApiKeys(String configured, String generated, String marked) {
        List<String> clients = Arrays.stream(configured == null ? new String[0] : configured.split(","))
                .map(String::strip)
                .filter(k -> !k.isEmpty())
                .toList();
        for (int i = 0; i < clients.size(); i++) {
            requireLength(clients.get(i), "AGENT_API_KEYS (key " + (i + 1) + " of " + clients.size() + ")");
        }
        List<String> playgroundKeys = new ArrayList<>();
        if (generated != null) {
            playgroundKeys.add(generated);
        }
        String mark = marked == null ? "" : marked.strip();
        if (clients.contains(mark)) {
            playgroundKeys.add(mark);
        } else if (!mark.isEmpty()) {
            log.warn("AGENT_PLAYGROUND_KEY is not one of AGENT_API_KEYS and was ignored: on the backend it only marks "
                    + "which of them is the playground's, and adds no key");
        }
        List<byte[]> all = new ArrayList<>(clients.stream().map(ApiKeys::bytes).toList());
        if (generated != null) {
            all.add(bytes(generated));
        }
        this.keys = List.copyOf(all);
        this.playground = playgroundKeys.stream().map(ApiKeys::bytes).toList();
        this.playgroundHashes = playgroundKeys.stream().map(AuditContext::hash).toList();
        if (keys.isEmpty()) {
            log.warn("No API keys (AGENT_API_KEYS is empty and there is no generated playground key): "
                    + "every protected route will answer 401");
        }
    }

    private static byte[] bytes(String key) {
        return key.getBytes(StandardCharsets.UTF_8);
    }

    /** The key file, created when missing, when generation is on; null when it is off or the file cannot be written. */
    private static String playground(boolean generate, String oldVariable, String keyFile, String dataDir) {
        if (oldVariable != null && !oldVariable.isBlank()) {
            log.warn("AGENT_API_KEY is no longer read and was ignored: a playground key from a variable must be one of "
                    + "AGENT_API_KEYS (on the front it is now AGENT_PLAYGROUND_KEY)");
        }
        Path file = keyFile == null || keyFile.isBlank() ? Path.of(dataDir, PLAYGROUND_FILE) : Path.of(keyFile.strip());
        if (!generate) {
            if (Files.exists(file)) {
                log.warn("Ignored the playground key in {}: AGENT_PLAYGROUND_KEY_GENERATE is false, so only "
                        + "AGENT_API_KEYS are accepted", file);
            }
            return null;
        }
        try {
            return KeyFile.readOrCreate(file, ApiKeys::generate, ApiKeys::validPlaygroundKey);
        } catch (UncheckedIOException e) {
            log.warn("Could not write the playground key to {} ({}): only AGENT_API_KEYS are accepted; a front in "
                    + "another service needs one of them in AGENT_PLAYGROUND_KEY", file, e.getCause().getMessage());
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
        return anyEqual(keys, bytes(candidate));
    }

    /** Whether the key is the playground key: the one the front's proxy adds to every /api call. */
    public boolean isPlayground(String candidate) {
        return candidate != null && anyEqual(playground, bytes(candidate));
    }

    /** Whether a caller hash ({@link AuditContext#hash}) is the playground key's: the run came from the screen. */
    public boolean isPlaygroundCaller(String callerHash) {
        return callerHash != null && anyEqual(playgroundHashes.stream().map(ApiKeys::bytes).toList(), bytes(callerHash));
    }

    /** Constant-time against every entry, without stopping at the first match. */
    private static boolean anyEqual(List<byte[]> entries, byte[] candidate) {
        boolean match = false;
        for (byte[] entry : entries) {
            match |= MessageDigest.isEqual(entry, candidate);
        }
        return match;
    }

    /** First 5 characters + "***" + last 3; only "***" for keys of 8 characters or fewer. */
    public static String mask(String key) {
        if (key == null || key.length() <= 8) {
            return "***";
        }
        return key.substring(0, 5) + "***" + key.substring(key.length() - 3);
    }
}
