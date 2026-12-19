package ai.agent.configuration;

import ai.agent.llm.RecommendedModels;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.Name;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * LLM providers, default model and aliases ({@code agent.llm.*}). A {@code default} that is empty or
 * names no model ({@code openai:}) becomes the recommended model of the first provider with a key ({@link RecommendedModels});
 * empty when none has one.
 */
@ConfigurationProperties(prefix = "agent.llm")
public record AgentLlmProperties(
        @Name("default") String defaultModel,
        @DefaultValue("0.3") Double temperature,
        @DefaultValue("60s") Duration timeout,
        @DefaultValue("2") Integer maxRetries,
        Map<String, Provider> providers,
        Map<String, Alias> aliases,
        Discovery discovery) {

    public AgentLlmProperties {
        providers = providers == null ? Map.of() : Map.copyOf(providers);
        aliases = aliases == null ? Map.of() : Map.copyOf(aliases);
        if (defaultModel == null || defaultModel.isBlank() || defaultModel.strip().endsWith(":")) {
            defaultModel = RecommendedModels.defaultModel(providers).orElse("");
        }
        discovery = discovery == null ? Discovery.DEFAULTS : discovery;
    }

    /** Whether the model list of this provider is fetched from its API (its own flag, else the global one). */
    public boolean discovers(String providerId) {
        Provider provider = providers.get(providerId);
        Boolean own = provider == null ? null : provider.discover();
        return own != null ? own : discovery.enabled();
    }

    /**
     * One declared provider. Empty {@code apiKey} keeps it declared but inactive;
     * {@code models} are the favorites of the model list (and its fallback when discovery fails);
     * {@code discover} overrides {@code agent.llm.discovery.enabled} for this provider.
     */
    public record Provider(String type, String apiKey, String baseUrl,
                           Duration timeout, Integer maxRetries, Integer maxTokens, List<String> models,
                           Boolean discover) {

        public Provider {
            models = models == null ? List.of()
                    : models.stream().map(String::strip).filter(m -> !m.isEmpty()).toList();
        }

        public boolean active() {
            return apiKey != null && !apiKey.isBlank();
        }
    }

    /**
     * Logical model name: {@code model} is "provider:model"; {@code temperature} is optional.
     */
    public record Alias(String model, Double temperature) {}

    /**
     * Model discovery ({@code agent.llm.discovery.*}): providers' own model lists, kept for {@code ttl}
     * (or {@code failureTtl} after a failure), waiting at most {@code timeout} per listing.
     */
    public record Discovery(@DefaultValue("true") boolean enabled,
                            @DefaultValue("1h") Duration ttl,
                            @DefaultValue("1m") Duration failureTtl,
                            @DefaultValue("5s") Duration timeout) {

        public static final Discovery DEFAULTS =
                new Discovery(true, Duration.ofHours(1), Duration.ofMinutes(1), Duration.ofSeconds(5));
    }
}
