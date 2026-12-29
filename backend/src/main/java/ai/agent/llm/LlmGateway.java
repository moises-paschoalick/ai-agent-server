package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.exception.NonRetriableException;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Single entry point for model calls: resolves the provider from {@code model}
 * and sends the request with that provider's parameters.
 */
@Slf4j
@Component
public class LlmGateway {

    private static final long FIRST_RETRY_DELAY_MS = 500;

    private final ModelRouter router;
    private final ProviderRegistry registry;
    private final Double defaultTemperature;
    /** Null when the limit is off. */
    private final Integer conversationMaxTokens;

    public LlmGateway(ModelRouter router, ProviderRegistry registry, AgentLlmProperties properties) {
        this.router = router;
        this.registry = registry;
        this.defaultTemperature = properties.temperature();
        this.conversationMaxTokens = properties.maxTokens() == 0 ? null : properties.maxTokens();
    }

    public LlmResult chat(String model, List<ChatMessage> messages, CallOptions options) {
        return chat(model, messages, List.of(), options);
    }

    /** Sends {@code tools} too; asks the provider for one tool call at a time when there are tools. */
    public LlmResult chat(String model, List<ChatMessage> messages, List<ToolSpecification> tools, CallOptions options) {
        Prepared prepared = prepare(model, messages, tools, options);
        return new LlmResult(prepared.resolved().providerId(), prepared.resolved().modelName(),
                prepared.provider().chatModel(prepared.resolved().modelName()).chat(prepared.request()));
    }

    /**
     * The call of a conversation, answered in pieces: {@code onDelta} gets each piece of text as it
     * arrives, on the provider's thread; tool calls only come complete, in the result. Without a limit of
     * its own, the answer gets the one of conversations ({@code agent.llm.max-tokens}). Blocks until
     * the model finishes and throws what {@code chat} would throw; {@link StreamCancelledException} as soon as
     * {@code cancel} is set, or when {@code onDelta} fails (the reader is gone), closing the connection. A passing
     * failure before anything arrives is repeated, as many times as {@code chat} repeats it.
     */
    public LlmResult stream(String model, List<ChatMessage> messages, List<ToolSpecification> tools, CallOptions options,
                            Consumer<String> onDelta, CancelSignal cancel) {
        Prepared prepared = prepare(model, messages, tools,
                options.maxTokens() == null ? options.withMaxTokens(conversationMaxTokens) : options);
        LlmProvider provider = prepared.provider();
        StreamingChatModel streaming = provider.streamingChatModel(prepared.resolved().modelName());
        for (int retries = 0; ; retries++) {
            ModelStream call = new ModelStream(onDelta, cancel);
            try {
                return new LlmResult(prepared.resolved().providerId(), prepared.resolved().modelName(),
                        call.run(streaming, prepared.request(), provider.timeout()));
            } catch (StreamCancelledException e) {
                throw e;
            } catch (RuntimeException e) {
                if (call.started() || retries >= provider.maxRetries() || e instanceof NonRetriableException) {
                    throw e;
                }
                log.warn("Call to {} failed ({}); trying again ({} of {})", model, e.getClass().getSimpleName(),
                        retries + 1, provider.maxRetries());
                pause(FIRST_RETRY_DELAY_MS << retries, cancel);
            }
        }
    }

    private static void pause(long millis, CancelSignal cancel) {
        CountDownLatch cancelled = new CountDownLatch(1);
        try (CancelSignal.Registration ignored = cancel.onCancel(cancelled::countDown)) {
            if (cancelled.await(millis, TimeUnit.MILLISECONDS)) {
                throw new StreamCancelledException();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StreamCancelledException();
        }
    }

    private record Prepared(ResolvedModel resolved, LlmProvider provider, ChatRequest request) {}

    private Prepared prepare(String model, List<ChatMessage> messages, List<ToolSpecification> tools, CallOptions options) {
        ResolvedModel resolved = router.resolve(model);
        LlmProvider provider = registry.provider(resolved.providerId());

        boolean sampling = SamplingSupport.accepts(provider.type(), resolved.modelName());
        CallOptions effective = new CallOptions(
                sampling ? firstNonNull(options.temperature(), resolved.aliasTemperature(), defaultTemperature) : null,
                sampling ? options.topP() : null,
                // One tool at a time only when the execution asks for it, and only with tools (OpenAI refuses the flag without them)
                options.maxTokens(), options.oneToolAtATime() && !tools.isEmpty());

        ChatRequest.Builder request = ChatRequest.builder()
                .messages(messages)
                .parameters(provider.parameters(effective, resolved.modelName(), !tools.isEmpty()));
        if (!tools.isEmpty()) {
            request.toolSpecifications(tools);
        }
        return new Prepared(resolved, provider, request.build());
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
