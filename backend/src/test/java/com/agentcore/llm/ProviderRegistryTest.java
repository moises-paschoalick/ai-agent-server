package com.agentcore.llm;

import com.agentcore.configuration.AgentLlmProperties;
import com.agentcore.errors.ValidationException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.agentcore.llm.LlmTestFixtures.active;
import static com.agentcore.llm.LlmTestFixtures.inactive;
import static com.agentcore.llm.LlmTestFixtures.properties;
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
    void inactiveDefaultProviderFailsStartup() {
        assertThatThrownBy(() -> registry(properties("off:m", Map.of("off", inactive("fake")), Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'off'");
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
}
