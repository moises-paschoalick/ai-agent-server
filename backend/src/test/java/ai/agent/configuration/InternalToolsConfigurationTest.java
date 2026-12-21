package ai.agent.configuration;

import ai.agent.tools.ToolDefinition;
import ai.agent.tools.internal.InternalToolExecutor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ai.agent.llm.keys.LlmSettings;

import static org.assertj.core.api.Assertions.assertThat;

class InternalToolsConfigurationTest {

    @Configuration
    @EnableConfigurationProperties(AgentLlmProperties.class)
    static class Llm {
        @Bean
        LlmSettings llmSettings(AgentLlmProperties properties) {
            return LlmSettings.of(properties);
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Llm.class, InternalToolsConfiguration.class)
            .withPropertyValues("agent.llm.default=openai:gpt-5.4-mini",
                    "agent.llm.providers.openai.type=openai-compatible",
                    "agent.llm.providers.openai.api-key=sk-test");

    @Test
    void withoutAModelThereIsNoTool() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(InternalToolExecutor.class).definitions()).isEmpty();
        });
    }

    @Test
    void openAiModelTurnsGenerateImageOn() {
        runner.withPropertyValues("agent.image.model=openai:gpt-image-1").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(InternalToolExecutor.class).definitions()).extracting(ToolDefinition::name)
                    .containsExactly("generate_image");
        });
    }

    private void failsNaming(String variable, String... properties) {
        runner.withPropertyValues(properties).run(context -> assertThat(context).hasFailed()
                .getFailure().rootCause().hasMessageContaining(variable));
    }

    @Test
    void badConfigurationStopsTheStartup() {
        failsNaming("AGENT_IMAGE_MODEL", "agent.image.model=openrouter:google/gemini-2.5-flash-image");
        failsNaming("AGENT_IMAGE_MODEL", "agent.image.model=gpt-image-1");
        failsNaming("AGENT_IMAGE_MODEL", "agent.image.model=openai:gpt-image-1", "agent.llm.providers.openai.api-key=");
        failsNaming("AGENT_IMAGE_SIZE", "agent.image.model=openai:gpt-image-1", "agent.image.size=800x600");
        failsNaming("AGENT_IMAGE_MAX_PER_MESSAGE", "agent.image.model=openai:gpt-image-1", "agent.image.max-per-message=0");
    }
}
