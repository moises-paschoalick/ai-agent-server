package ai.agent.llm;

/**
 * Creates providers of one adapter type ("openai-compatible", "anthropic", "gemini").
 */
public interface LlmProviderFactory {

    String type();

    LlmProvider create(String id, ProviderSettings settings);

    /**
     * Reads the provider's own model list with the provider's key, base URL and timeout;
     * null when this type cannot list models.
     */
    default ModelLister modelLister(ProviderSettings settings) {
        return null;
    }
}
