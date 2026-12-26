package ai.agent.configuration;

import ai.agent.llm.keys.LlmSettings;
import ai.agent.tools.internal.GenerateImageTool;
import ai.agent.tools.internal.InternalTool;
import ai.agent.tools.internal.InternalToolExecutor;
import ai.agent.llm.provider.OpenAiImageModels;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The internal tools turned on by configuration. A bad configuration stops the startup with a
 * message naming the AGENT_IMAGE_* variable, as a bad provider configuration does.
 */
@Configuration
@EnableConfigurationProperties(ImageProperties.class)
public class InternalToolsConfiguration {

    static final String IMAGE_PROVIDER = "openai";

    @Bean
    InternalToolExecutor internalToolExecutor(ImageProperties image, LlmSettings llm) {
        List<InternalTool> tools = new ArrayList<>();
        if (image.enabled()) {
            tools.add(generateImage(image, llm::current));
        }
        return new InternalToolExecutor(tools);
    }

    static GenerateImageTool generateImage(ImageProperties image, AgentLlmProperties llm) {
        return generateImage(image, () -> llm);
    }

    /** The key is read at each image: one saved later in the playground is used. */
    static GenerateImageTool generateImage(ImageProperties image, Supplier<AgentLlmProperties> llm) {
        String value = image.model().strip();
        int colon = value.indexOf(':');
        if (colon <= 0 || colon == value.length() - 1) {
            throw new IllegalStateException("AGENT_IMAGE_MODEL must be provider:model, for example openai:gpt-image-2, got '"
                    + value + "'");
        }
        String providerId = value.substring(0, colon);
        String modelName = value.substring(colon + 1);
        if (!IMAGE_PROVIDER.equals(providerId)) {
            throw new IllegalStateException("AGENT_IMAGE_MODEL: only the '" + IMAGE_PROVIDER
                    + "' provider can generate images for now, got '" + providerId + "'");
        }
        AgentLlmProperties.Provider provider = llm.get().providers().get(providerId);
        if (provider == null || !provider.active()) {
            throw new IllegalStateException("AGENT_IMAGE_MODEL uses the '" + providerId
                    + "' provider, which has no API key (OPENAI_API_KEY)");
        }
        String size = image.size() == null || image.size().isBlank() ? "1024x1024" : image.size().strip();
        if (!GenerateImageTool.SIZES.contains(size)) {
            throw new IllegalStateException("AGENT_IMAGE_SIZE must be one of " + String.join(", ", GenerateImageTool.SIZES)
                    + ", got '" + size + "'");
        }
        if (image.maxPerMessage() < 1) {
            throw new IllegalStateException("AGENT_IMAGE_MAX_PER_MESSAGE must be at least 1, got " + image.maxPerMessage());
        }
        return new GenerateImageTool(size, image.maxPerMessage(), image.timeout(),
                s -> {
                    AgentLlmProperties.Provider now = llm.get().providers().get(providerId);
                    return OpenAiImageModels.create(now.apiKey(), now.baseUrl(), modelName, s, image.timeout());
                });
    }
}
