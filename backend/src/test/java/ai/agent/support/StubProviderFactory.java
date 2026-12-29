package ai.agent.support;

import ai.agent.llm.CallOptions;
import ai.agent.llm.LlmProvider;
import ai.agent.llm.DiscoveredModel;
import ai.agent.llm.ModelPricing;
import ai.agent.llm.ModelScores;
import ai.agent.llm.LlmProviderFactory;
import ai.agent.llm.ModelLister;
import ai.agent.llm.ProviderSettings;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Provider type "stub" for tests: every model name is served by the shared {@link StubChatModel}
 * (and, streaming, by {@link StubStreamingChatModel} over the same script).
 */
@Component
public class StubProviderFactory implements LlmProviderFactory {

    public static final String TYPE = "stub";

    private final StubChatModel model;
    private final StubStreamingChatModel streaming;
    /** The options of the last call, to check what the execution asked for (one tool at a time or not). */
    private volatile CallOptions lastOptions;

    public StubProviderFactory(StubChatModel model, StubStreamingChatModel streaming) {
        this.model = model;
        this.streaming = streaming;
    }

    @Override
    public String type() {
        return TYPE;
    }

    public CallOptions lastOptions() {
        return lastOptions;
    }

    /** Fixed published list: two chat models (one also the default, one that also draws and takes no tools) and an embedding model. */
    @Override
    public ModelLister modelLister(ProviderSettings settings) {
        return () -> List.of(
                new DiscoveredModel("stub-model", "Stub Model", 1000, 1700000000L, true, List.of("text", "image"),
                        null, null, new ModelPricing(0.1, 0.4), new ModelScores(65, 3)),
                new DiscoveredModel("discovered-chat", null, null, 0, true, null, List.of("text", "image"), false),
                new DiscoveredModel("stub-embedding", null, null, 0, false));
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
            public EmbeddingModel embeddingModel(String modelName) {
                return new StubEmbeddingModel();
            }

            @Override
            public ChatRequestParameters parameters(CallOptions options) {
                lastOptions = options;
                return ChatRequestParameters.builder()
                        .temperature(options.temperature())
                        .topP(options.topP())
                        .maxOutputTokens(options.maxTokens())
                        .build();
            }
        };
    }
}
