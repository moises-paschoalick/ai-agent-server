package ai.agent.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentLlmPropertiesTest {

    @Test
    void bindsProvidersAliasesAndDefaults() {
        Map<String, String> source = Map.of(
                "agent.llm.default", "openai:gpt-5.4-mini",
                "agent.llm.providers.openai.type", "openai-compatible",
                "agent.llm.providers.openai.api-key", "k",
                "agent.llm.providers.openrouter.type", "openai-compatible",
                "agent.llm.providers.openrouter.base-url", "https://openrouter.ai/api/v1",
                "agent.llm.providers.openrouter.timeout", "30s",
                "agent.llm.aliases.fast.model", "openrouter:meta-llama/llama-3.3-70b-instruct:free",
                "agent.llm.aliases.fast.temperature", "0.2");

        AgentLlmProperties properties = new Binder(new MapConfigurationPropertySource(source))
                .bindOrCreate("agent.llm", AgentLlmProperties.class);

        assertThat(properties.defaultModel()).isEqualTo("openai:gpt-5.4-mini");
        assertThat(properties.temperature()).isEqualTo(0.3);
        assertThat(properties.timeout()).isEqualTo(Duration.ofSeconds(60));
        assertThat(properties.maxRetries()).isEqualTo(2);
        assertThat(properties.providers().get("openai").active()).isTrue();
        assertThat(properties.providers().get("openrouter").active()).isFalse();
        assertThat(properties.providers().get("openrouter").baseUrl()).isEqualTo("https://openrouter.ai/api/v1");
        assertThat(properties.providers().get("openrouter").timeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(properties.aliases().get("fast").model()).isEqualTo("openrouter:meta-llama/llama-3.3-70b-instruct:free");
        assertThat(properties.aliases().get("fast").temperature()).isEqualTo(0.2);
    }

    private static AgentLlmProperties withMaxTokens(String value) {
        return new Binder(new MapConfigurationPropertySource(Map.of("agent.llm.default", "openai:m", "agent.llm.max-tokens", value)))
                .bindOrCreate("agent.llm", AgentLlmProperties.class);
    }

    @Test
    void theTokenLimitOfConversations() {
        assertThat(new Binder(new MapConfigurationPropertySource(Map.of("agent.llm.default", "openai:m")))
                .bindOrCreate("agent.llm", AgentLlmProperties.class).maxTokens()).isEqualTo(4096);
        assertThat(withMaxTokens("0").maxTokens()).isZero();
        assertThatThrownBy(() -> withMaxTokens("-1")).hasStackTraceContaining("AGENT_LLM_MAX_TOKENS");
    }

    @Test
    void discoveryDefaultsWhenNothingIsSet() {
        AgentLlmProperties properties = new Binder(new MapConfigurationPropertySource(Map.of(
                "agent.llm.default", "openai:m",
                "agent.llm.providers.openai.type", "openai-compatible")))
                .bindOrCreate("agent.llm", AgentLlmProperties.class);

        assertThat(properties.discovery()).isEqualTo(AgentLlmProperties.Discovery.DEFAULTS);
        assertThat(properties.discovery().enabled()).isTrue();
        assertThat(properties.discovery().ttl()).isEqualTo(Duration.ofHours(1));
        assertThat(properties.discovery().failureTtl()).isEqualTo(Duration.ofMinutes(1));
        assertThat(properties.discovery().timeout()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.discovers("openai")).isTrue();
    }

    @Test
    void bindsDiscoveryAndTheProviderOverride() {
        AgentLlmProperties properties = new Binder(new MapConfigurationPropertySource(Map.of(
                "agent.llm.default", "openai:m",
                "agent.llm.discovery.enabled", "false",
                "agent.llm.discovery.ttl", "10m",
                "agent.llm.providers.openai.type", "openai-compatible",
                "agent.llm.providers.openrouter.type", "openai-compatible",
                "agent.llm.providers.openrouter.discover", "true")))
                .bindOrCreate("agent.llm", AgentLlmProperties.class);

        assertThat(properties.discovery().enabled()).isFalse();
        assertThat(properties.discovery().ttl()).isEqualTo(Duration.ofMinutes(10));
        assertThat(properties.discovery().failureTtl()).isEqualTo(Duration.ofMinutes(1));
        assertThat(properties.discovers("openai")).isFalse();
        assertThat(properties.discovers("openrouter")).isTrue();
    }
}
