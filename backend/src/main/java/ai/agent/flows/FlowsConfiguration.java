package ai.agent.flows;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** {@code agent.flows.*} checked at startup: a bad value stops it with a message that names the variable. */
@Configuration
@EnableConfigurationProperties(FlowProperties.class)
public class FlowsConfiguration {

    @Bean
    FlowSettings flowSettings(FlowProperties properties) {
        return FlowSettings.of(properties);
    }
}
