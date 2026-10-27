package com.agentcore.llm;

import com.agentcore.configuration.AgentLlmProperties;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.agentcore.llm.LlmTestFixtures.properties;
import static org.assertj.core.api.Assertions.assertThat;

class ModelCatalogTest {

    private static AgentLlmProperties.Provider provider(String apiKey, String... models) {
        return new AgentLlmProperties.Provider("fake", apiKey, null, null, null, null, List.of(models));
    }

    private static ModelCatalog catalog(AgentLlmProperties properties) {
        return new ModelCatalog(properties, new ProviderRegistry(properties, List.of(new LlmTestFixtures.RecordingFactory())));
    }

    @Test
    void defaultThenAliasesThenModelsOfActiveProvidersWithoutDuplicates() {
        AgentLlmProperties properties = properties("openai:gpt-5.4-mini",
                Map.of("openai", provider("key", "gpt-5.4-mini", " gpt-5.4 ", ""),
                        "anthropic", provider("", "claude-sonnet-4-5"),
                        "gemini", provider("key")),
                Map.of("fast", new AgentLlmProperties.Alias("openai:gpt-5.4-mini", null),
                        "cheap", new AgentLlmProperties.Alias("gemini:flash", 0.2)));

        assertThat(catalog(properties).models())
                .containsExactly("openai:gpt-5.4-mini", "cheap", "fast", "openai:gpt-5.4");
    }

    @Test
    void onlyTheDefaultWhenNothingElseIsDeclared() {
        AgentLlmProperties properties = properties("main:m", Map.of("main", provider("key")), Map.of());

        assertThat(catalog(properties).models()).containsExactly("main:m");
    }
}
