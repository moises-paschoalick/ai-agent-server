package ai.agent.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Image generation ({@code agent.image.*}) for the generate_image internal tool. Empty {@code model}
 * keeps the tool off; otherwise it is "provider:model" (only the "openai" provider for now).
 */
@ConfigurationProperties(prefix = "agent.image")
public record ImageProperties(
        String model,
        @DefaultValue("1024x1024") String size,
        @DefaultValue("2") int maxPerMessage,
        @DefaultValue("120s") Duration timeout) {

    public boolean enabled() {
        return model != null && !model.isBlank();
    }
}
