package ai.agent.llm.provider;

import ai.agent.llm.CachingLlmProvider;
import ai.agent.llm.CallOptions;
import ai.agent.llm.LlmProvider;
import ai.agent.llm.LlmProviderFactory;
import ai.agent.llm.ModelLister;
import ai.agent.llm.ProviderSettings;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiChatRequestParameters;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Any API that speaks the OpenAI chat format: OpenAI, OpenRouter, Grok, Groq, Ollama, vLLM...
 */
@Component
public class OpenAiCompatibleProviderFactory implements LlmProviderFactory {

    public static final String TYPE = "openai-compatible";

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public ModelLister modelLister(ProviderSettings settings) {
        return new OpenAiCompatibleModelLister(settings);
    }

    /**
     * If it is OpenAI itself (or Azure), whose rules the compatible servers do not share. They want the limit
     * in {@code max_completion_tokens} (their reasoning models refuse {@code max_tokens}); many compatible
     * servers only know {@code max_tokens}.
     */
    static boolean isOpenAi(String baseUrl) {
        if (baseUrl == null) {
            return true;
        }
        String host = URI.create(baseUrl.strip()).getHost();
        return host != null && Stream.of("openai.com", "openai.azure.com")
                .anyMatch(known -> host.equalsIgnoreCase(known) || host.toLowerCase(Locale.ROOT).endsWith("." + known));
    }

    @Override
    public LlmProvider create(String id, ProviderSettings settings) {
        return new CachingLlmProvider(id, TYPE, settings) {

            @Override
            protected ChatModel buildModel(String modelName) {
                return OpenAiChatModel.builder()
                        .baseUrl(settings.baseUrl())
                        .apiKey(settings.apiKey())
                        .modelName(modelName)
                        .timeout(settings.timeout())
                        .maxRetries(settings.maxRetries())
                        .build();
            }

            @Override
            protected StreamingChatModel buildStreamingModel(String modelName) {
                return OpenAiStreamingChatModel.builder()
                        .baseUrl(settings.baseUrl())
                        .apiKey(settings.apiKey())
                        .modelName(modelName)
                        .timeout(settings.timeout())
                        // The reasoning text only tells that the call is alive, and gives the handle that closes it
                        .returnThinking(true)
                        .build();
            }

            @Override
            protected EmbeddingModel buildEmbeddingModel(String modelName) {
                return OpenAiEmbeddingModel.builder()
                        .baseUrl(settings.baseUrl())
                        .apiKey(settings.apiKey())
                        .modelName(modelName)
                        .timeout(settings.timeout())
                        .maxRetries(settings.maxRetries())
                        .build();
            }

            @Override
            public ChatRequestParameters parameters(CallOptions options) {
                OpenAiChatRequestParameters.Builder parameters = OpenAiChatRequestParameters.builder();
                if (isOpenAi(settings.baseUrl())) {
                    parameters.maxCompletionTokens(options.maxTokens());
                } else {
                    parameters.maxOutputTokens(options.maxTokens());
                }
                return parameters
                        .temperature(options.temperature())
                        .topP(options.topP())
                        .parallelToolCalls(options.oneToolAtATime() ? Boolean.FALSE : null)
                        .build();
            }

            @Override
            public ChatRequestParameters parameters(CallOptions options, String modelName, boolean withTools) {
                ChatRequestParameters parameters = parameters(options);
                if (!withTools || !isOpenAi(settings.baseUrl()) || !OpenAiToolCalls.onlyWithoutReasoning(modelName)) {
                    return parameters;
                }
                return parameters.overrideWith(OpenAiChatRequestParameters.builder()
                        .reasoningEffort(OpenAiToolCalls.NO_REASONING).build());
            }
        };
    }
}
