package com.agentcore.configuration;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class LangChainConfig {

    @Bean
    public ChatModel chatModel(
            @Value("${agent.llm.api-key}") String apiKey,
            @Value("${agent.llm.base-url}") String baseUrl,
            @Value("${agent.llm.model}") String model,
            @Value("${agent.llm.temperature}") Double temperature){

        return OpenAiChatModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(model)
                .temperature(temperature)
                .build();
    }

}
