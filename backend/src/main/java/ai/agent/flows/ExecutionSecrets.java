package ai.agent.flows;

import ai.agent.security.SecretMasker;

import java.util.Comparator;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * The secrets decrypted during one execution: masked in its steps, errors and result. Each one also goes to the
 * global {@link SecretMasker}, for the logs.
 */
public final class ExecutionSecrets {

    public static final String MASK = "****";
    private static final int MIN_LENGTH = 4;

    private final Set<String> values = new CopyOnWriteArraySet<>();

    public void register(String secret) {
        if (secret != null && secret.length() >= MIN_LENGTH) {
            values.add(secret);
            SecretMasker.register(secret);
        }
    }

    public String mask(String text) {
        if (text == null || values.isEmpty()) {
            return text;
        }
        String masked = text;
        for (String secret : values.stream().sorted(Comparator.comparingInt(String::length).reversed()).toList()) {
            masked = masked.replace(secret, MASK);
        }
        return masked;
    }
}
