package com.gotocode.langchain.controller;

import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.input.Prompt;
import dev.langchain4j.model.input.PromptTemplate;
import dev.langchain4j.model.openai.OpenAiChatModel;
import static dev.langchain4j.model.openai.OpenAiChatModelName.GPT_3_5_TURBO;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/ai")
public class PromptController {

    @Value("${openai.api.key}")
    private String openAiApiKey;

    @PostMapping("/joke")
    public String generateJoke(@RequestBody JokeRequest request) {
        PromptTemplate promptTemplate = PromptTemplate
                .from("Tell me a {{adjective}} joke about {{content}} in Portugues.");

        Map<String, Object> variables = new HashMap<>();
        variables.put("adjective", request.adjective);
        variables.put("content", request.content());

        Prompt prompt = promptTemplate.apply(variables);

        ChatLanguageModel model = OpenAiChatModel.builder()
                .apiKey(openAiApiKey)
                .modelName(GPT_3_5_TURBO)
                .temperature(0.3)
                .build();
        String response = model.generate(prompt.text());

        return response;

    }

    public record JokeRequest(String adjective, String content) {}
}
