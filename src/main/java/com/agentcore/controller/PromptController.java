package com.agentcore.controller;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.input.Prompt;
import dev.langchain4j.model.input.PromptTemplate;

import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/ai")
public class PromptController {

    private static final PromptTemplate JOKE_TEMPLATE =
            PromptTemplate.from("Tell me a {{adjective}} joke about {{content}} in Portugues");

    private final ChatModel chatModel;

    public PromptController(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    @PostMapping("/joke")
    public String generateJoke(@RequestBody JokeRequest request) {
        Prompt prompt = JOKE_TEMPLATE.apply(Map.of(
            "adjective", request.adjective(),
            "content", request.content()));

        return chatModel.chat(prompt.text());
    }

    public record JokeRequest(String adjective, String content) {}
}
