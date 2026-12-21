package ai.agent.llm.keys;

import ai.agent.configuration.AgentLlmProperties;
import ai.agent.errors.ApiException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.llm.RecommendedModels;
import ai.agent.security.SecretCipher;
import ai.agent.security.SecretMasker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The LLM settings in use: {@code agent.llm.*} plus the provider keys saved from the playground. A key set by an
 * environment variable wins and cannot be changed here. Saving or removing a key rebuilds the settings and tells the
 * listeners (the provider registry, the model discovery), so it takes effect without a restart. When
 * {@code agent.llm.default} was not set, the default model follows the keys: the recommended one of the first provider
 * with a key.
 */
@Slf4j
@Component
public class LlmSettings {

    /** Shortest and longest key accepted; provider keys are 30 to 200 characters. */
    static final int MIN_LENGTH = 20;
    static final int MAX_LENGTH = 500;

    public enum Source { ENV, STORED, NONE }

    public record KeyStatus(String providerId, Source source, String masked) {}

    private final AgentLlmProperties base;
    private final boolean autoDefault;
    private final ProviderKeyStore store;
    private final SecretCipher cipher;
    private final Clock clock;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private volatile AgentLlmProperties current;
    private volatile Map<String, String> stored = Map.of();

    @Autowired
    public LlmSettings(AgentLlmProperties base, ProviderKeyStore store, SecretCipher cipher, Clock clock) {
        this.base = base;
        this.store = store;
        this.cipher = cipher;
        this.clock = clock;
        String recommended = RecommendedModels.defaultModel(base.providers()).orElse("");
        this.autoDefault = base.defaultModel().isEmpty() || base.defaultModel().equals(recommended);
        rebuild();
    }

    /** Only the variables, no saved keys (tests and tools that build the gateway by hand). */
    public static LlmSettings of(AgentLlmProperties properties) {
        return new LlmSettings(properties);
    }

    private LlmSettings(AgentLlmProperties properties) {
        this.base = properties;
        this.autoDefault = false;
        this.store = null;
        this.cipher = null;
        this.clock = Clock.systemUTC();
        this.current = properties;
    }

    public AgentLlmProperties current() {
        return current;
    }

    /** Called after each change, in the order they were added. */
    public void onChange(Runnable listener) {
        listeners.add(listener);
    }

    /** The declared providers with where their key comes from, the key shown only by its ends. */
    public List<KeyStatus> keys() {
        List<KeyStatus> result = new ArrayList<>();
        current.providers().forEach((id, provider) -> {
            AgentLlmProperties.Provider own = base.providers().get(id);
            Source source = own.active() ? Source.ENV : stored.containsKey(id) ? Source.STORED : Source.NONE;
            result.add(new KeyStatus(id, source, source == Source.NONE ? null : mask(provider.apiKey())));
        });
        return result;
    }

    public KeyStatus key(String providerId) {
        return keys().stream().filter(k -> k.providerId().equals(providerId)).findFirst()
                .orElseThrow(() -> new NotFoundException("No provider found with id '" + providerId + "'."));
    }

    public synchronized KeyStatus save(String providerId, String apiKey) {
        requireEditable(providerId);
        String key = apiKey == null ? "" : apiKey.strip();
        if (key.length() < MIN_LENGTH || key.length() > MAX_LENGTH || key.chars().anyMatch(Character::isWhitespace)) {
            throw new ValidationException("api_key must be the provider's key: " + MIN_LENGTH + " to " + MAX_LENGTH
                    + " characters, without spaces.", "api_key");
        }
        store.save(providerId, cipher.encrypt(owner(providerId), key), clock.millis());
        log.info("Saved the API key of provider '{}' from the playground", providerId);
        rebuild();
        return key(providerId);
    }

    public synchronized KeyStatus remove(String providerId) {
        requireEditable(providerId);
        if (store.delete(providerId)) {
            log.info("Removed the API key of provider '{}' saved from the playground", providerId);
            rebuild();
        }
        return key(providerId);
    }

    private void requireEditable(String providerId) {
        AgentLlmProperties.Provider own = base.providers().get(providerId);
        if (own == null) {
            throw new NotFoundException("No provider found with id '" + providerId + "'.");
        }
        if (store == null) {
            throw new IllegalStateException("No key store.");
        }
        if (own.active()) {
            throw new ApiException(HttpStatus.CONFLICT, "invalid_request_error", "conflict",
                    "The key of '" + providerId + "' comes from an environment variable; change it there.");
        }
    }

    private void rebuild() {
        Map<String, String> readable = new LinkedHashMap<>();
        store.all().forEach((id, encrypted) -> {
            if (!base.providers().containsKey(id)) {
                return;
            }
            try {
                String key = cipher.decrypt(owner(id), encrypted);
                SecretMasker.register(key);
                readable.put(id, key);
            } catch (SecretCipher.UnreadableSecretException e) {
                log.warn("The saved API key of provider '{}' cannot be read: {} Save it again in the playground.", id, e.getMessage());
            }
        });
        Map<String, AgentLlmProperties.Provider> providers = new LinkedHashMap<>();
        base.providers().forEach((id, provider) -> providers.put(id,
                !provider.active() && readable.containsKey(id) ? provider.withApiKey(readable.get(id)) : provider));
        String defaultModel = autoDefault ? RecommendedModels.defaultModel(providers).orElse("") : base.defaultModel();
        this.stored = Map.copyOf(readable);
        this.current = base.with(providers, defaultModel);
        listeners.forEach(Runnable::run);
    }

    /** Bound into the ciphertext, so a key cannot be moved to another provider. */
    private static String owner(String providerId) {
        return "provider-key:" + providerId;
    }

    /** First 7 and last 4 characters, e.g. sk-proj…a1B2. */
    static String mask(String key) {
        if (key == null || key.length() < MIN_LENGTH) {
            return "***";
        }
        return key.substring(0, 7) + "…" + key.substring(key.length() - 4);
    }
}
