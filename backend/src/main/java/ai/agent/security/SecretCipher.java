package ai.agent.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Encrypts the secrets kept in the storage (AES-256-GCM). The key is {@code AGENT_SECRETS_KEY} or, without it,
 * secrets.key in the data directory, generated when the first secret is encrypted and never at startup: a lost
 * key is not replaced in silence, only when someone stores a secret again. Each value is bound to its owner's id,
 * so it cannot be moved to another record. A malformed key, in the variable or in the file, stops the startup.
 */
@Slf4j
@Component
public class SecretCipher {

    static final String KEY_FILE = "secrets.key";
    private static final int KEY_BYTES = 32;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String MISSING = "The secrets key is missing: restore AGENT_SECRETS_KEY or the secrets.key "
            + "file of the data directory, or set the bot token (or the other secret) again.";
    private static final String WRONG = "The stored secret cannot be read with the current secrets key "
            + "(AGENT_SECRETS_KEY or secrets.key): restore the key that encrypted it, or set the bot token (or the other secret) again.";

    /** The secret cannot be read: no key, another key, or a changed value. */
    public static class UnreadableSecretException extends RuntimeException {
        UnreadableSecretException(String message) {
            super(message);
        }
    }

    /** No key and none can be written: secrets cannot be stored. */
    public static class KeyUnavailableException extends RuntimeException {
        KeyUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Where a generated key goes; null when the key comes from the variable. */
    private final Path file;
    private final boolean postgres;
    private volatile SecretKeySpec key;

    /** Only the variable, never a file. */
    public SecretCipher(String encodedKey) {
        this.file = null;
        this.postgres = false;
        this.key = blank(encodedKey) ? null : parse(encodedKey.strip(), "AGENT_SECRETS_KEY");
    }

    @Autowired
    public SecretCipher(@Value("${agent.secrets-key:}") String encodedKey,
                        @Value("${agent.data-dir:./data}") String dataDir,
                        @Value("${agent.store.type:memory}") String storeType) {
        this.postgres = "postgres".equalsIgnoreCase(storeType);
        if (!blank(encodedKey)) {
            this.file = null;
            this.key = parse(encodedKey.strip(), "AGENT_SECRETS_KEY");
        } else {
            this.file = Path.of(dataDir, KEY_FILE);
            String stored = KeyFile.read(file, SecretCipher::validKey);
            this.key = stored == null ? null : parse(stored, file.toString());
        }
    }

    /**
     * Makes sure there is a key, generating secrets.key when there is none, before a secret is stored.
     *
     * @throws KeyUnavailableException when the key file cannot be written
     */
    public synchronized void ensureKey() {
        if (key != null) {
            return;
        }
        if (file == null) {
            throw new KeyUnavailableException("AGENT_SECRETS_KEY is not set.", null);
        }
        try {
            String encoded = KeyFile.readOrCreate(file, SecretCipher::generate, SecretCipher::validKey);
            key = parse(encoded, file.toString());
        } catch (UncheckedIOException e) {
            throw new KeyUnavailableException("Could not store the secrets key in " + file + ": set AGENT_SECRETS_KEY "
                    + "(32 bytes in base64) to store secrets.", e);
        }
        if (postgres) {
            log.warn("Generated the secrets key in {}. With AGENT_STORE=postgres, keep this file between deploys or set "
                    + "AGENT_SECRETS_KEY with its content: without it, the stored bot tokens cannot be read.", file);
        } else {
            log.info("Generated the secrets key in {}", file);
        }
    }

    public String encrypt(String ownerId, String secret) {
        ensureKey();
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, nonce, ownerId).doFinal(secret.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(NONCE_BYTES + encrypted.length).put(nonce).put(encrypted).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt the secret.", e);
        }
    }

    public String decrypt(String ownerId, String encrypted) {
        if (key == null) {
            throw new UnreadableSecretException(MISSING);
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(encrypted);
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            byte[] nonce = new byte[NONCE_BYTES];
            buffer.get(nonce);
            byte[] body = new byte[buffer.remaining()];
            buffer.get(body);
            return new String(cipher(Cipher.DECRYPT_MODE, nonce, ownerId).doFinal(body), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new UnreadableSecretException(WRONG);
        }
    }

    private Cipher cipher(int mode, byte[] nonce, String ownerId) throws GeneralSecurityException {
        if (key == null) {
            throw new IllegalStateException("No secrets key.");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(ownerId.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String generate() {
        byte[] bytes = new byte[KEY_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static boolean validKey(String encoded) {
        try {
            return Base64.getDecoder().decode(encoded).length == KEY_BYTES;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static SecretKeySpec parse(String encoded, String source) {
        if (!validKey(encoded)) {
            throw new IllegalStateException(source + " must be 32 bytes in base64 (any 32 random bytes; for example, "
                    + "openssl rand -base64 32).");
        }
        return new SecretKeySpec(Base64.getDecoder().decode(encoded), "AES");
    }
}
