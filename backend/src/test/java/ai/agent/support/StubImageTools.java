package ai.agent.support;

import ai.agent.tools.internal.GenerateImageTool;
import ai.agent.tools.internal.InternalToolExecutor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Duration;
import java.util.List;

/** With test.image.stub=true, generate_image is on and draws with the StubImageModel (limit 2 per message). */
@Configuration
@ConditionalOnProperty(name = "test.image.stub", havingValue = "true")
public class StubImageTools {

    @Bean
    @Primary
    InternalToolExecutor stubInternalTools(StubImageModel images) {
        return new InternalToolExecutor(List.of(new GenerateImageTool("1024x1024", 2, Duration.ofSeconds(5), size -> images)));
    }
}
