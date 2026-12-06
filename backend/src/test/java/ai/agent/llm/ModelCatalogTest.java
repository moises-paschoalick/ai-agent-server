package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static ai.agent.llm.LlmTestFixtures.properties;
import static org.assertj.core.api.Assertions.assertThat;

class ModelCatalogTest {

    private static AgentLlmProperties.Provider provider(String apiKey, String... models) {
        return new AgentLlmProperties.Provider("fake", apiKey, null, null, null, null, List.of(models), null);
    }

    private static ModelCatalog catalog(AgentLlmProperties properties) {
        return catalog(properties, Map.of());
    }

    private static ModelCatalog catalog(AgentLlmProperties properties, Map<String, ModelLister> listers) {
        ModelDiscovery discovery = new ModelDiscovery(listers, properties.discovery(), System::currentTimeMillis);
        return new ModelCatalog(properties, new ProviderRegistry(properties, List.of(new LlmTestFixtures.RecordingFactory())),
                discovery);
    }

    private static DiscoveredModel found(String name, String displayName, Integer context) {
        return new DiscoveredModel(name, displayName, context, 10, true);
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

    @Test
    void entriesListDefaultAliasesDeclaredThenDiscoveredByProvider() {
        AgentLlmProperties properties = properties("openai:gpt-5.4-mini",
                Map.of("openai", provider("key", "gpt-5.4"),
                        "openrouter", provider("key", "google/gemini-3-flash-preview"),
                        "anthropic", provider("", "claude-sonnet-4-5")),
                Map.of("fast", new AgentLlmProperties.Alias("openrouter:google/gemini-3-flash-preview", null)));

        List<ModelEntry> entries = catalog(properties, Map.of(
                "openrouter", () -> List.of(found("z/last", null, null),
                        found("google/gemini-3-flash-preview", "Gemini 3 Flash Preview", 1048576),
                        found("a/first", "First", 8000)),
                "openai", () -> List.of(found("gpt-5.4-mini", "GPT Mini", 400000), found("gpt-5.5", null, null))))
                .entries();

        assertThat(entries).containsExactly(
                new ModelEntry("openai:gpt-5.4-mini", "openai", "GPT Mini", 400000, 10, true),
                new ModelEntry("fast", "alias", "openrouter:google/gemini-3-flash-preview", 1048576, 0, true),
                new ModelEntry("openai:gpt-5.4", "openai", null, null, 0, true),
                new ModelEntry("openrouter:google/gemini-3-flash-preview", "openrouter", "Gemini 3 Flash Preview", 1048576, 10, true),
                new ModelEntry("openai:gpt-5.5", "openai", null, null, 10, false),
                new ModelEntry("openrouter:a/first", "openrouter", "First", 8000, 10, false),
                new ModelEntry("openrouter:z/last", "openrouter", null, null, 10, false));
    }

    @Test
    void failedDiscoveryLeavesOnlyTheFavorites() {
        AgentLlmProperties properties = properties("openai:m",
                Map.of("openai", provider("key"), "openrouter", provider("key", "google/gemini-3-flash-preview")), Map.of());

        List<ModelEntry> entries = catalog(properties, Map.of("openrouter", () -> {
            throw new ModelListException("HTTP 500");
        })).entries();

        assertThat(entries).extracting(ModelEntry::id)
                .containsExactly("openai:m", "openrouter:google/gemini-3-flash-preview");
    }

    @Test
    void inactiveProvidersStayOutOfTheEntries() {
        AgentLlmProperties properties = properties("main:m",
                Map.of("main", provider("key"), "anthropic", provider("", "claude-sonnet-4-5")), Map.of());

        assertThat(catalog(properties).entries()).extracting(ModelEntry::id).containsExactly("main:m");
    }

    @Test
    void getModelsIgnoresDiscovery() {
        AgentLlmProperties properties = properties("main:m", Map.of("main", provider("key", "a")), Map.of());

        assertThat(catalog(properties, Map.of("main", () -> List.of(found("b", null, null)))).models())
                .containsExactly("main:m", "main:a");
    }
}
