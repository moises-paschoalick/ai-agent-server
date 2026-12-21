package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import ai.agent.llm.keys.LlmSettings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The models used when nobody chose one, per provider, so the key of a single provider is all the configuration needed.
 * <ul>
 *   <li>{@code generation}: writes the instructions and tools of an assistant. One long answer per assistant, so quality
 *   weighs more than price: the best of the provider's middle price range, not its most expensive model.</li>
 *   <li>{@code chat}: the default model ({@code agent.llm.default} empty). It answers every message and must take tools in
 *   Chat Completions, which OpenAI's GPT-6 models only do in the Responses API.</li>
 * </ul>
 * Reviewed in December 2026 (price and Artificial Analysis intelligence index on OpenRouter's public list).
 */
@Component
public class RecommendedModels {

    record Models(String baseUrl, String generation, String chat) {}

    /** By provider id, in the order the default provider is chosen when several have a key. */
    private static final Map<String, Models> BY_PROVIDER = new LinkedHashMap<>();

    static {
        BY_PROVIDER.put("openai", new Models("https://api.openai.com", "gpt-6.2-sol", "gpt-5.4-mini"));
        BY_PROVIDER.put("anthropic", new Models(null, "claude-sonnet-5-5", "claude-haiku-5-5"));
        BY_PROVIDER.put("gemini", new Models(null, "gemini-4-hydrogen", "gemini-3.8-flash"));
        BY_PROVIDER.put("openrouter", new Models("https://openrouter.ai", "anthropic/claude-sonnet-5.5", "anthropic/claude-haiku-5.5"));
        BY_PROVIDER.put("xai", new Models("https://api.x.ai", "grok-4.7", "grok-4.7"));
    }

    private final Supplier<AgentLlmProperties> settings;
    private final ProviderRegistry registry;

    public RecommendedModels(AgentLlmProperties properties, ProviderRegistry registry) {
        this.settings = () -> properties;
        this.registry = registry;
    }

    /** Follows the keys saved in the playground. */
    @Autowired
    public RecommendedModels(LlmSettings llm, ProviderRegistry registry) {
        this.settings = llm::current;
        this.registry = registry;
    }

    /** "provider:model" that writes assistants and tools, of the default provider; empty when it has no recommendation. */
    public Optional<String> generation() {
        if (!registry.hasDefault()) {
            return Optional.empty();
        }
        String id = registry.defaultModel().providerId();
        Models models = BY_PROVIDER.get(id);
        return models != null && official(models, settings.get().providers().get(id)) ? Optional.of(id + ":" + models.generation()) : Optional.empty();
    }

    /** "provider:model" of the first provider with a key; empty when none has one. */
    public static Optional<String> defaultModel(Map<String, AgentLlmProperties.Provider> providers) {
        return BY_PROVIDER.keySet().stream()
                .filter(id -> providers.containsKey(id) && providers.get(id).active())
                .findFirst().map(id -> id + ":" + BY_PROVIDER.get(id).chat());
    }

    /** False when the base URL is another service's (Ollama, a proxy), which may not have these models. */
    private static boolean official(Models models, AgentLlmProperties.Provider provider) {
        String url = provider.baseUrl();
        return url == null || url.isBlank() || (models.baseUrl() != null && (url + "/").startsWith(models.baseUrl() + "/"));
    }
}
