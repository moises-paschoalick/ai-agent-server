package ai.agent.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Encrypts the secrets kept in the storage (AES-256-GCM) with {@code AGENT_SECRETS_KEY}. Each value is
 * bound to its owner's id, so it cannot be moved to another record. Without a key the server works, but
 * nothing can be encrypted or read; a malformed key stops the startup.
 */
@Component
public class SecretCipher {

    private static final int KEY_BYTES = 32;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** The secret cannot be read: no key, another key, or a changed value. */
    public static class UnreadableSecretException extends RuntimeException {
        UnreadableSecretException(String message) {
            super(message);
        }
    }

    private final SecretKeySpec key;

    public SecretCipher(@Value("${agent.secrets-key:}") String encodedKey) {
        this.key = encodedKey == null || encodedKey.isBlank() ? null : parse(encodedKey.strip());
    }

    public boolean available() {
        return key != null;
    }

    public String encrypt(String ownerId, String secret) {
        if (key == null) {
            throw new IllegalStateException("AGENT_SECRETS_KEY is not set.");
        }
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
            throw new UnreadableSecretException("AGENT_SECRETS_KEY is not set.");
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
            throw new UnreadableSecretException("The stored secret cannot be read with the current AGENT_SECRETS_KEY.");
        }
    }

    private Cipher cipher(int mode, byte[] nonce, String ownerId) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(ownerId.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private static SecretKeySpec parse(String encoded) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            bytes = new byte[0];
        }
        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException(
                    "AGENT_SECRETS_KEY must be 32 bytes in base64 (generate one with: openssl rand -base64 32).");
        }
        return new SecretKeySpec(bytes, "AES");
    }
}
