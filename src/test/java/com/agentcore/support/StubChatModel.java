package com.agentcore.support;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * ChatModel for tests: returns a scripted answer or throws a configured exception,
 * and records the last request. No network.
 */
public class StubChatModel implements ChatModel {

    public static final String MODEL_NAME = "stub-model";

    private volatile String answer = "stub joke";
    private volatile RuntimeException failure;
    private volatile ChatRequest lastRequest;
    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public ChatResponse doChat(ChatRequest request) {
        calls.incrementAndGet();
        lastRequest = request;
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

    public ChatRequest lastRequest() {
        return lastRequest;
    }

    public int calls() {
        return calls.get();
    }

    public void reset() {
        answer("stub joke");
        lastRequest = null;
        calls.set(0);
    }
}
