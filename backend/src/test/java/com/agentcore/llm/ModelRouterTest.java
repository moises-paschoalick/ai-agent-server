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

class ModelRouterTest {

    private final ModelRouter router = new ModelRouter(new ProviderRegistry(
            properties("openai:gpt-5.4-mini",
                    Map.of("openai", active("fake"), "openrouter", active("fake"), "anthropic", inactive("fake")),
                    Map.of("fast", new AgentLlmProperties.Alias("openrouter:meta-llama/llama-3.3-70b-instruct:free", null),
                            "creative", new AgentLlmProperties.Alias("openai:gpt-5.4", 0.9))),
            List.of(new LlmTestFixtures.RecordingFactory())));

    @Test
    void emptyUsesDefault() {
        assertThat(router.resolve(null)).isEqualTo(new ResolvedModel("openai", "gpt-5.4-mini", null));
        assertThat(router.resolve("  ")).isEqualTo(new ResolvedModel("openai", "gpt-5.4-mini", null));
    }

    @Test
    void aliasUsesItsTargetAndTemperature() {
        assertThat(router.resolve("fast"))
                .isEqualTo(new ResolvedModel("openrouter", "meta-llama/llama-3.3-70b-instruct:free", null));
        assertThat(router.resolve("creative")).isEqualTo(new ResolvedModel("openai", "gpt-5.4", 0.9));
    }

    @Test
    void providerPrefixKeepsColonsInTheModelName() {
        assertThat(router.resolve("openrouter:meta-llama/llama-3.3-70b-instruct:free"))
                .isEqualTo(new ResolvedModel("openrouter", "meta-llama/llama-3.3-70b-instruct:free", null));
    }

    @Test
    void plainNameGoesToDefaultProvider() {
        assertThat(router.resolve("gpt-5.4-nano")).isEqualTo(new ResolvedModel("openai", "gpt-5.4-nano", null));
    }

    @Test
    void prefixThatIsNotAProviderGoesToDefaultProvider() {
        assertThat(router.resolve("meta-llama/llama-3:free"))
                .isEqualTo(new ResolvedModel("openai", "meta-llama/llama-3:free", null));
    }

    @Test
    void inactiveProviderIsRejected() {
        assertThatThrownBy(() -> router.resolve("anthropic:claude-sonnet-4-5"))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Provider 'anthropic' is not configured.");
    }
}
