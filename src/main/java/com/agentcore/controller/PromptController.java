package com.agentcore.controller;

import com.agentcore.errors.ApiException;
import com.agentcore.errors.LlmRateLimitException;
import com.agentcore.errors.LlmTimeoutException;
import com.agentcore.errors.LlmUpstreamException;
import com.agentcore.errors.ValidationException;
import com.agentcore.services.JokeDictionary;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.input.PromptTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * LLM health check and easter egg: asks the model for a joke and reports
 * which model answered and how long it took. Intentionally left out of the README.
 */
@Slf4j
@RestController
@RequestMapping("/ai")
public class PromptController {

    static final int MAX_TERM_LENGTH = 100;

    private static final PromptTemplate JOKE_TEMPLATE =
            PromptTemplate.from("Conte uma piada {{adjective}} sobre {{content}}, em português do Brasil.");

    private final ChatModel chatModel;
    private final JokeDictionary dictionary;
    private final String configuredModel;

    public PromptController(ChatModel chatModel,
                            JokeDictionary dictionary,
                            @Value("${agent.llm.model}") String configuredModel) {
        this.chatModel = chatModel;
        this.dictionary = dictionary;
        this.configuredModel = configuredModel;
    }

    @GetMapping("/joke")
    public JokeResponse randomJoke() {
        return joke(null, null);
    }

    @PostMapping("/joke")
    public JokeResponse generateJoke(@RequestBody(required = false) JokeRequest request) {
        return request == null ? joke(null, null) : joke(request.adjective(), request.content());
    }

    private JokeResponse joke(String adjective, String content) {
        String chosenAdjective = termOrRandom("adjective", adjective, dictionary::randomAdjective);
        String chosenContent = termOrRandom("content", content, dictionary::randomContent);

        String prompt = JOKE_TEMPLATE.apply(Map.of(
                "adjective", chosenAdjective,
                "content", chosenContent)).text();

        long start = System.nanoTime();
        ChatResponse response;
        try {
            response = chatModel.chat(ChatRequest.builder()
                    .messages(UserMessage.from(prompt))
                    .build());
        } catch (RuntimeException e) {
            throw translate(e);
        }
        long latencyMs = (System.nanoTime() - start) / 1_000_000;

        String model = response.modelName() != null ? response.modelName() : configuredModel;
        return new JokeResponse(chosenAdjective, chosenContent, response.aiMessage().text(), model, latencyMs);
    }

    private static String termOrRandom(String field, String value, java.util.function.Supplier<String> random) {
        if (value == null || value.isBlank()) {
            return random.get();
        }
        if (value.length() > MAX_TERM_LENGTH) {
            throw new ValidationException(field + " must have at most " + MAX_TERM_LENGTH + " characters");
        }
        return value.strip();
    }

    private static ApiException translate(RuntimeException e) {
        log.warn("Language model call failed: {}", e.getClass().getSimpleName());
        if (e instanceof RateLimitException) {
            return new LlmRateLimitException("The language model rate limit was exceeded.");
        }
        if (e instanceof TimeoutException) {
            return new LlmTimeoutException("The language model call timed out.");
        }
        return new LlmUpstreamException("The language model call failed.");
    }

    public record JokeRequest(String adjective, String content) {}

    public record JokeResponse(String adjective,
                               String content,
                               String joke,
                               String model,
                               @JsonProperty("latency_ms") long latencyMs) {}
}
