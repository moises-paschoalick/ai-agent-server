package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import ai.agent.errors.ValidationException;
import ai.agent.llm.keys.LlmSettings;
import ai.agent.security.SecretMasker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Builds the providers declared in {@code agent.llm.providers} and validates the configuration at startup: unknown
 * type, bad default or alias stop the application. Without any key the server still starts, and calls to a model
 * answer 400 until one is set. Built again when a key is saved or removed in the playground ({@link LlmSettings}).
 */
@Slf4j
@Component
public class ProviderRegistry {

    static final String NO_PROVIDER = "No LLM provider is configured. Add a key in the playground (Settings → Providers) "
            + "or set one of OPENAI_API_KEY, ANTHROPIC_API_KEY, GEMINI_API_KEY, OPENROUTER_API_KEY or XAI_API_KEY.";

    private final Map<String, LlmProviderFactory> byType;
    private volatile State state;

    /** "provider:model" split at the first ':'. */
    public record ModelRef(String providerId, String modelName) {}

    /** What one set of settings builds; replaced whole, so readers never see half of a change. */
    private record State(Map<String, String> declaredTypes, Map<String, LlmProvider> active, Map<String, ModelLister> listers,
                         ModelRef defaultModel, Map<String, AgentLlmProperties.Alias> aliases) {}

    public ProviderRegistry(AgentLlmProperties properties, List<LlmProviderFactory> factories) {
        this.byType = factories.stream().collect(Collectors.toMap(LlmProviderFactory::type, Function.identity()));
        this.state = build(properties);
    }

    @Autowired
    public ProviderRegistry(LlmSettings settings, List<LlmProviderFactory> factories) {
        this(settings.current(), factories);
        settings.onChange(() -> {
            this.state = build(settings.current());
            log.info("LLM providers with a key: {}", state.active().keySet());
        });
    }

    private State build(AgentLlmProperties properties) {
        Map<String, String> declaredTypes = new HashMap<>();
        Map<String, LlmProvider> active = new HashMap<>();
        Map<String, ModelLister> listers = new HashMap<>();
        properties.providers().forEach((id, provider) -> {
            LlmProviderFactory factory = byType.get(provider.type());
            if (factory == null) {
                throw new IllegalStateException("Provider '" + id + "' has unknown type '" + provider.type()
                        + "'; expected one of " + byType.keySet());
            }
            declaredTypes.put(id, provider.type());
            if (provider.active()) {
                SecretMasker.register(provider.apiKey());
                ProviderSettings settings = settings(provider, properties);
                active.put(id, factory.create(id, settings));
                ModelLister lister = properties.discovers(id) ? factory.modelLister(settings) : null;
                if (lister != null) {
                    listers.put(id, lister);
                }
            }
        });
        Map<String, AgentLlmProperties.Alias> aliases = properties.aliases();
        aliases.forEach((name, alias) -> {
            ModelRef target = split(declaredTypes, alias.model());
            if (target == null) {
                throw new IllegalStateException("Alias '" + name + "' must point to 'provider:model' with a declared provider, got '"
                        + alias.model() + "'");
            }
        });
        ModelRef defaultModel = parseDefault(declaredTypes, active, properties.defaultModel());
        return new State(Map.copyOf(declaredTypes), Map.copyOf(active), Map.copyOf(listers), defaultModel, aliases);
    }

    public boolean isDeclared(String providerId) {
        return state.declaredTypes().containsKey(providerId);
    }

    /** Declared with an api-key. */
    public boolean isActive(String providerId) {
        return state.active().containsKey(providerId);
    }

    /** Active provider, or 400 when it is declared without a key. */
    public LlmProvider provider(String providerId) {
        LlmProvider provider = state.active().get(providerId);
        if (provider == null) {
            throw new ValidationException(state.active().isEmpty() ? NO_PROVIDER : "Provider '" + providerId + "' is not configured.");
        }
        return provider;
    }

    /** Model listers of the active providers whose discovery is on, by provider id. */
    public Map<String, ModelLister> modelListers() {
        return state.listers();
    }

    /** The default model, or 400 when no provider has a key. */
    public ModelRef defaultModel() {
        ModelRef ref = state.defaultModel();
        if (ref == null) {
            throw new ValidationException(NO_PROVIDER);
        }
        return ref;
    }

    /** Whether there is a default model, that is, some provider has a key. */
    public boolean hasDefault() {
        return state.defaultModel() != null;
    }

    public Map<String, AgentLlmProperties.Alias> aliases() {
        return state.aliases();
    }

    /** Splits "provider:model" at the first ':' when the prefix is a declared provider; null otherwise. */
    public ModelRef split(String value) {
        return split(state.declaredTypes(), value);
    }

    private static ModelRef split(Map<String, String> declaredTypes, String value) {
        if (value == null) {
            return null;
        }
        int colon = value.indexOf(':');
        if (colon <= 0 || colon == value.length() - 1) {
            return null;
        }
        String prefix = value.substring(0, colon);
        return declaredTypes.containsKey(prefix) ? new ModelRef(prefix, value.substring(colon + 1)) : null;
    }

    /** Null, with a warning, when no provider has a key or the default one has none yet. */
    private static ModelRef parseDefault(Map<String, String> declaredTypes, Map<String, LlmProvider> active, String value) {
        if (value.isBlank()) {
            log.warn(NO_PROVIDER);
            return null;
        }
        ModelRef ref = split(declaredTypes, value);
        if (ref == null) {
            throw new IllegalStateException("agent.llm.default must be 'provider:model' with a declared provider, got '" + value + "'");
        }
        if (!active.containsKey(ref.providerId())) {
            log.warn("Default provider '{}' has no api-key yet: calls without a model answer 400 until it has one", ref.providerId());
            return null;
        }
        return ref;
    }

    private static ProviderSettings settings(AgentLlmProperties.Provider provider, AgentLlmProperties properties) {
        return new ProviderSettings(
                provider.apiKey(),
                provider.baseUrl(),
                provider.timeout() != null ? provider.timeout() : properties.timeout(),
                provider.maxRetries() != null ? provider.maxRetries() : properties.maxRetries(),
                provider.maxTokens());
    }
}
