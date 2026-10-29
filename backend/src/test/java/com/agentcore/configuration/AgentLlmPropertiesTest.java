package com.agentcore.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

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
}
