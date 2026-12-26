package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import dev.langchain4j.data.message.UserMessage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static ai.agent.llm.LlmTestFixtures.active;
import static ai.agent.llm.LlmTestFixtures.properties;
import static org.assertj.core.api.Assertions.assertThat;

class SamplingSupportTest {

    @Test
    void anthropicModelsAfterTheFourSixGenerationRefuseTemperature() {
        for (String model : List.of("claude-opus-4-7", "claude-opus-4-8", "claude-opus-5", "claude-opus-5-5",
                "claude-sonnet-5", "claude-sonnet-5-5", "claude-haiku-5-5", "claude-fable-5-2", "claude-mythos-5-2")) {
            assertThat(SamplingSupport.accepts("anthropic", model)).as(model).isFalse();
        }
    }

    @Test
    void olderAnthropicModelsAndOtherProvidersTakeIt() {
        for (String model : List.of("claude-opus-4-6", "claude-sonnet-4-6", "claude-haiku-4-5-20251001",
                "claude-opus-4-5-20251101", "claude-opus-4-1-20250805", "claude-sonnet-4-20250514",
                "claude-3-5-sonnet-latest", "claude-3-haiku-20240307")) {
            assertThat(SamplingSupport.accepts("anthropic", model)).as(model).isTrue();
        }
        assertThat(SamplingSupport.accepts("openai-compatible", "anthropic/claude-opus-5-5")).isTrue();
        assertThat(SamplingSupport.accepts("gemini", "gemini-3-pro")).isTrue();
    }

    @Test
    void openAiReasoningModelsAndGeminiFourRefuseItToo() {
        for (String model : List.of("gpt-6-luna", "gpt-6.1-terra", "gpt-6.2-sol", "openai/gpt-6.2-sol", "gpt-5.5",
                "gpt-5.6-terra", "openai/gpt-5.6-luna", "gpt-5", "gpt-5-mini", "o3-mini", "chat-latest")) {
            assertThat(SamplingSupport.accepts("openai-compatible", model)).as(model).isFalse();
        }
        assertThat(SamplingSupport.accepts("gemini", "gemini-4-hydrogen")).isFalse();
        for (String model : List.of("gpt-5.1", "gpt-5.2", "gpt-5.4", "gpt-5.4-mini", "gpt-5.4-nano", "gpt-4.1", "gpt-4o",
                "gpt-5-chat-latest", "openai/gpt-oss-120b")) {
            assertThat(SamplingSupport.accepts("openai-compatible", model)).as(model).isTrue();
        }
    }

    @Test
    void theGatewaySendsNeitherTemperatureNorTopPToThoseModels() {
        LlmTestFixtures.RecordingFactory factory = new LlmTestFixtures.RecordingFactory("anthropic");
        AgentLlmProperties properties = properties("anthropic:claude-haiku-5-5",
                Map.of("anthropic", active("anthropic")),
                Map.of("old", new AgentLlmProperties.Alias("anthropic:claude-haiku-4-5", 0.9)));
        ProviderRegistry registry = new ProviderRegistry(properties, List.of(factory));
        LlmGateway gateway = new LlmGateway(new ModelRouter(registry), registry, properties);
        CallOptions chosen = new CallOptions(0.7, 0.9, null, false);

        gateway.chat("anthropic:claude-haiku-5-5", List.of(UserMessage.from("oi")), chosen);
        assertThat(factory.requests.getLast().parameters().temperature()).isNull();
        assertThat(factory.requests.getLast().parameters().topP()).isNull();

        gateway.chat("anthropic:claude-haiku-4-5", List.of(UserMessage.from("oi")), chosen);
        assertThat(factory.requests.getLast().parameters().temperature()).isEqualTo(0.7);
        assertThat(factory.requests.getLast().parameters().topP()).isEqualTo(0.9);

        SamplingSupport sampling = new SamplingSupport(new ModelRouter(registry), registry);
        assertThat(sampling.accepts("anthropic:claude-opus-5-5")).isFalse();
        assertThat(sampling.accepts("old")).isTrue();
        assertThat(sampling.accepts(null)).isFalse();
        assertThat(sampling.accepts("unknown:model")).isTrue();
    }
}
