package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import ai.agent.errors.ValidationException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static ai.agent.llm.LlmTestFixtures.active;
import static ai.agent.llm.LlmTestFixtures.inactive;
import static ai.agent.llm.LlmTestFixtures.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProviderRegistryTest {

    private static ProviderRegistry registry(AgentLlmProperties properties) {
        return new ProviderRegistry(properties, List.of(new LlmTestFixtures.RecordingFactory()));
    }

    @Test
    void activeAndInactiveProviders() {
        ProviderRegistry registry = registry(properties("main:m",
                Map.of("main", active("fake"), "off", inactive("fake")), Map.of()));

        assertThat(registry.provider("main").id()).isEqualTo("main");
        assertThat(registry.isDeclared("off")).isTrue();
        assertThatThrownBy(() -> registry.provider("off"))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Provider 'off' is not configured.");
    }

    @Test
    void unknownTypeFailsStartup() {
        assertThatThrownBy(() -> registry(properties("x:m", Map.of("x", active("foo")), Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'x'");
    }

    @Test
    void defaultWithoutProviderPrefixFailsStartup() {
        assertThatThrownBy(() -> registry(properties("gpt-5.4-mini", Map.of("main", active("fake")), Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("agent.llm.default");
    }

    @Test
    void inactiveDefaultProviderStartsWithoutADefault() {
        ProviderRegistry registry = registry(properties("off:m", Map.of("off", inactive("fake")), Map.of()));
        assertThat(registry.hasDefault()).isFalse();
        assertThatThrownBy(registry::defaultModel).isInstanceOf(ValidationException.class).hasMessageContaining("No LLM provider");
    }

    @Test
    void aliasToUndeclaredProviderFailsStartup() {
        assertThatThrownBy(() -> registry(properties("main:m", Map.of("main", active("fake")),
                Map.of("fast", new AgentLlmProperties.Alias("naoexiste:modelo", null)))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'fast'");
    }

    @Test
    void splitUsesTheFirstColonOnlyForDeclaredProviders() {
        ProviderRegistry registry = registry(properties("main:m", Map.of("main", active("fake")), Map.of()));

        assertThat(registry.split("main:a/b:free")).isEqualTo(new ProviderRegistry.ModelRef("main", "a/b:free"));
        assertThat(registry.split("meta-llama/llama-3:free")).isNull();
        assertThat(registry.split("plain")).isNull();
    }

    @Test
    void modelListersOnlyForActiveProvidersWithDiscoveryOn() {
        AgentLlmProperties.Provider noDiscovery =
                new AgentLlmProperties.Provider("fake", "key", null, null, null, null, null, false);
        LlmTestFixtures.RecordingFactory factory = new LlmTestFixtures.RecordingFactory();
        ProviderRegistry registry = new ProviderRegistry(properties("main:m",
                Map.of("main", active("fake"), "off", inactive("fake"), "quiet", noDiscovery), Map.of()),
                List.of(factory));

        assertThat(registry.modelListers()).containsOnlyKeys("main");
        assertThat(factory.listerSettings).hasSize(1);
    }

    @Test
    void globalDiscoveryOffLeavesNoListers() {
        AgentLlmProperties base = properties("main:m", Map.of("main", active("fake")), Map.of());
        AgentLlmProperties off = new AgentLlmProperties(base.defaultModel(), base.temperature(), base.timeout(),
                base.maxRetries(), base.maxTokens(), base.providers(), base.aliases(),
                new AgentLlmProperties.Discovery(false, Duration.ofHours(1), Duration.ofMinutes(1), Duration.ofSeconds(5)));

        assertThat(new ProviderRegistry(off, List.of(new LlmTestFixtures.RecordingFactory())).modelListers()).isEmpty();
    }
}
