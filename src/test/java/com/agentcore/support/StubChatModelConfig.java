package com.agentcore.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class StubChatModelConfig {

    @Bean
    @Primary
    public StubChatModel stubChatModel() {
        return new StubChatModel();
    }
}
