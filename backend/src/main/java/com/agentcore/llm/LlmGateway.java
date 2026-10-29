package com.agentcore.llm;

import com.agentcore.configuration.AgentLlmProperties;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Single entry point for model calls: resolves the provider from {@code model}
 * and sends the request with that provider's parameters.
 */
@Component
public class LlmGateway {

    private final ModelRouter router;
    private final ProviderRegistry registry;
    private final Double defaultTemperature;

    public LlmGateway(ModelRouter router, ProviderRegistry registry, AgentLlmProperties properties) {
        this.router = router;
        this.registry = registry;
        this.defaultTemperature = properties.temperature();
    }

    public LlmResult chat(String model, List<ChatMessage> messages, CallOptions options) {
        return chat(model, messages, List.of(), options);
    }

    /** Sends {@code tools} too; asks the provider for one tool call at a time when there are tools. */
    public LlmResult chat(String model, List<ChatMessage> messages, List<ToolSpecification> tools, CallOptions options) {
        ResolvedModel resolved = router.resolve(model);
        LlmProvider provider = registry.provider(resolved.providerId());

        CallOptions effective = new CallOptions(
                firstNonNull(options.temperature(), resolved.aliasTemperature(), defaultTemperature),
                options.topP(), options.maxTokens(), options.oneToolAtATime() || !tools.isEmpty());

        ChatRequest.Builder request = ChatRequest.builder()
                .messages(messages)
                .parameters(provider.parameters(effective));
        if (!tools.isEmpty()) {
            request.toolSpecifications(tools);
        }

        return new LlmResult(resolved.providerId(), resolved.modelName(),
                provider.chatModel(resolved.modelName()).chat(request.build()));
    }

    private static Double firstNonNull(Double... values) {
        for (Double value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }
}
