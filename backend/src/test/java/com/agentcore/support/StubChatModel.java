package com.agentcore.support;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ChatModel for tests: serves queued (scripted) responses in order, then the default answer
 * or configured failure; records every request and the requested model name. No network.
 */
@Component
public class StubChatModel implements ChatModel {

    public static final String MODEL_NAME = "stub-model";

    private volatile String answer = "stub joke";
    private volatile RuntimeException failure;
    private volatile ChatRequest lastRequest;
    private volatile String lastModelName;
    private final AtomicInteger calls = new AtomicInteger();
    private final Deque<Object> script = new ArrayDeque<>();
    private final List<ChatRequest> requests = new ArrayList<>();
    private final List<Runnable> resetListeners = new ArrayList<>();

    /** A scripted answer delivered only after {@code release} is counted down. */
    private record Blocking(CountDownLatch release, ChatResponse response) {}

    @Override
    public ChatResponse doChat(ChatRequest request) {
        Object next;
        synchronized (this) {
            calls.incrementAndGet();
            lastRequest = request;
            requests.add(request);
            next = script.poll();
        }
        if (next instanceof Blocking blocking) {
            try {
                blocking.release().await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return blocking.response();
        }
        if (next instanceof RuntimeException scripted) {
            throw scripted;
        }
        if (next instanceof ChatResponse scripted) {
            return scripted;
        }
        if (failure != null) {
            throw failure;
        }
        return ChatResponse.builder()
                .aiMessage(AiMessage.from(answer))
                .modelName(MODEL_NAME)
                .build();
    }

    public void answer(String answer) {
        this.answer = answer;
        this.failure = null;
    }

    public void fail(RuntimeException failure) {
        this.failure = failure;
    }

    public synchronized void enqueue(ChatResponse response) {
        script.add(response);
    }

    public void enqueueText(String text) {
        enqueueText(text, null);
    }

    public void enqueueText(String text, TokenUsage usage) {
        enqueue(ChatResponse.builder().aiMessage(AiMessage.from(text)).modelName(MODEL_NAME).tokenUsage(usage).build());
    }

    /** One model turn asking for the given tools. */
    public void enqueueToolCalls(ToolExecutionRequest... calls) {
        enqueueToolCalls(null, calls);
    }

    public void enqueueToolCalls(TokenUsage usage, ToolExecutionRequest... calls) {
        enqueue(ChatResponse.builder().aiMessage(AiMessage.from(List.of(calls))).modelName(MODEL_NAME).tokenUsage(usage).build());
    }

    /** Next answer waits for {@code release} (to test cancellation while the model is running). */
    public synchronized void enqueueBlockingText(CountDownLatch release, String text) {
        script.add(new Blocking(release, ChatResponse.builder().aiMessage(AiMessage.from(text)).modelName(MODEL_NAME).build()));
    }

    public synchronized void enqueueFailure(RuntimeException failure) {
        script.add(failure);
    }

    public synchronized List<ChatRequest> requests() {
        return List.copyOf(requests);
    }

    public static ToolExecutionRequest call(String id, String name, String argumentsJson) {
        return ToolExecutionRequest.builder().id(id).name(name).arguments(argumentsJson).build();
    }

    public ChatRequest lastRequest() {
        return lastRequest;
    }

    public String lastModelName() {
        return lastModelName;
    }

    void requestedModel(String modelName) {
        this.lastModelName = modelName;
    }

    public int calls() {
        return calls.get();
    }

    public synchronized void reset() {
        answer("stub joke");
        script.clear();
        requests.clear();
        lastRequest = null;
        lastModelName = null;
        calls.set(0);
        resetListeners.forEach(Runnable::run);
    }

    /** Also reset with this model (the streaming stub, which serves the same script). */
    synchronized void onReset(Runnable listener) {
        resetListeners.add(listener);
    }
}
