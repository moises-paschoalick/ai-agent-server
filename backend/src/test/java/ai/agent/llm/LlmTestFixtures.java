package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.response.ChatResponse;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Plain-Java fixtures for registry, router and gateway tests (no Spring, no network).
 */
final class LlmTestFixtures {

    private LlmTestFixtures() {
    }

    static AgentLlmProperties.Provider active(String type) {
        return new AgentLlmProperties.Provider(type, "key", null, null, null, null, null, null);
    }

    static AgentLlmProperties.Provider inactive(String type) {
        return new AgentLlmProperties.Provider(type, "", null, null, null, null, null, null);
    }

    static AgentLlmProperties properties(String defaultModel,
                                         Map<String, AgentLlmProperties.Provider> providers,
                                         Map<String, AgentLlmProperties.Alias> aliases) {
        return new AgentLlmProperties(defaultModel, 0.3, Duration.ofSeconds(60), 2, 4096, providers, aliases, null);
    }

    /** Factory of type "fake" whose providers record every request and requested model. */
    static class RecordingFactory implements LlmProviderFactory {

        final List<String> requestedModels = new ArrayList<>();
        final List<ChatRequest> requests = new ArrayList<>();
        final List<CallOptions> options = new ArrayList<>();
        final List<ProviderSettings> listerSettings = new ArrayList<>();
        private final String type;

        RecordingFactory() {
            this("fake");
        }

        RecordingFactory(String type) {
            this.type = type;
        }

        @Override
        public ModelLister modelLister(ProviderSettings settings) {
            listerSettings.add(settings);
            return List::of;
        }

        @Override
        public String type() {
            return type;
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
                    return type;
                }

                @Override
                public ChatModel chatModel(String modelName) {
                    requestedModels.add(id + ":" + modelName);
                    return new ChatModel() {
                        @Override
                        public ChatResponse doChat(ChatRequest request) {
                            requests.add(request);
                            return ChatResponse.builder().aiMessage(AiMessage.from("ok")).build();
                        }
                    };
                }

                @Override
                public ChatRequestParameters parameters(CallOptions callOptions) {
                    options.add(callOptions);
                    return ChatRequestParameters.builder().temperature(callOptions.temperature()).topP(callOptions.topP()).build();
                }
            };
        }
    }
}
