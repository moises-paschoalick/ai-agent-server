package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The key of one provider is enough: the default model and the one that writes assistants come from it. */
class RecommendedModelsTest {

    private static final String OPENAI = "https://api.openai.com/v1";

    /** All five declared, as in application.properties; only {@code keys} have one. */
    private static AgentLlmProperties properties(String defaultModel, String openAiUrl, String... keys) {
        Map<String, AgentLlmProperties.Provider> providers = new LinkedHashMap<>();
        Map.of("openai", openAiUrl, "openrouter", "https://openrouter.ai/api/v1", "xai", "https://api.x.ai/v1", "anthropic", "", "gemini", "")
                .forEach((id, url) -> providers.put(id, new AgentLlmProperties.Provider("fake", List.of(keys).contains(id) ? "key" : "",
                        url.isEmpty() ? null : url, null, null, null, null, null)));
        return LlmTestFixtures.properties(defaultModel, providers, Map.of());
    }

    private static String generation(AgentLlmProperties properties) {
        return new RecommendedModels(properties, registry(properties)).generation().orElse(null);
    }

    private static ProviderRegistry registry(AgentLlmProperties properties) {
        return new ProviderRegistry(properties, List.of(new LlmTestFixtures.RecordingFactory()));
    }

    @Test
    void oneKeyOfAnyProviderIsEnough() {
        Map.of("openai", List.of("openai:gpt-5.4-mini", "openai:gpt-6.2-sol"),
                "anthropic", List.of("anthropic:claude-haiku-5-5", "anthropic:claude-sonnet-5-5"),
                "gemini", List.of("gemini:gemini-3.8-flash", "gemini:gemini-4-hydrogen"),
                "openrouter", List.of("openrouter:anthropic/claude-haiku-5.5", "openrouter:anthropic/claude-sonnet-5.5"),
                "xai", List.of("xai:grok-4.7", "xai:grok-4.7")).forEach((id, expected) -> {
            AgentLlmProperties properties = properties("openai:", OPENAI, id);
            assertThat(properties.defaultModel()).isEqualTo(expected.get(0));
            assertThat(generation(properties)).isEqualTo(expected.get(1));
        });
    }

    @Test
    void severalKeysFollowTheOrderAndAnExplicitDefaultWins() {
        assertThat(properties("", OPENAI, "xai", "openrouter", "anthropic").defaultModel()).isEqualTo("anthropic:claude-haiku-5-5");

        AgentLlmProperties chosen = properties("openrouter:some/model", OPENAI, "openai", "openrouter");
        assertThat(chosen.defaultModel()).isEqualTo("openrouter:some/model");
        assertThat(generation(chosen)).isEqualTo("openrouter:anthropic/claude-sonnet-5.5");
    }

    @Test
    void anotherServiceBehindTheOpenAiProviderHasNoGenerationModel() {
        for (String url : List.of("http://localhost:11434/v1", "https://api.openai.com.evil.example/v1")) {
            AgentLlmProperties properties = properties("openai:", url, "openai");
            assertThat(properties.defaultModel()).isEqualTo("openai:gpt-5.4-mini");
            assertThat(generation(properties)).isNull();
        }
    }

    @Test
    void withoutAnyKeyItStartsAndTheErrorSaysWhatToSet() {
        ProviderRegistry registry = registry(properties("openai:", OPENAI));
        assertThat(registry.hasDefault()).isFalse();
        assertThatThrownBy(registry::defaultModel).hasMessageContaining("Settings → Providers").hasMessageContaining("ANTHROPIC_API_KEY");
    }
}
