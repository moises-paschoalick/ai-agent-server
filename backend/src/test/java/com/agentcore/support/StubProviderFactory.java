package com.agentcore.support;

import com.agentcore.llm.CallOptions;
import com.agentcore.llm.LlmProvider;
import com.agentcore.llm.LlmProviderFactory;
import com.agentcore.llm.ProviderSettings;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import org.springframework.stereotype.Component;

/**
 * Provider type "stub" for tests: every model name is served by the shared {@link StubChatModel}
 * (and, streaming, by {@link StubStreamingChatModel} over the same script).
 */
@Component
public class StubProviderFactory implements LlmProviderFactory {

    public static final String TYPE = "stub";

    private final StubChatModel model;
    private final StubStreamingChatModel streaming;

    public StubProviderFactory(StubChatModel model, StubStreamingChatModel streaming) {
        this.model = model;
        this.streaming = streaming;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public LlmProvider create(String id, ProviderSettings settings) {
        return new LlmProvider() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public String type() {
                return TYPE;
            }

            @Override
            public ChatModel chatModel(String modelName) {
                model.requestedModel(modelName);
                return model;
            }

            @Override
            public StreamingChatModel streamingChatModel(String modelName) {
                model.requestedModel(modelName);
                return streaming;
            }

            @Override
            public ChatRequestParameters parameters(CallOptions options) {
                return ChatRequestParameters.builder()
                        .temperature(options.temperature())
                        .topP(options.topP())
                        .maxOutputTokens(options.maxTokens())
                        .build();
            }
        };
    }
}
