package com.agentcore.support;

import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.PartialResponse;
import dev.langchain4j.model.chat.response.PartialResponseContext;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.chat.response.StreamingHandle;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * StreamingChatModel for tests: answers with the next scripted response of {@link StubChatModel}
 * (so the same script serves both modes), its text sent word by word on another thread, like a
 * real provider. Tool calls come complete, at the end. Optional delay between pieces and a
 * failure after a number of pieces; both are cleared by {@link StubChatModel#reset()}.
 */
@Component
public class StubStreamingChatModel implements StreamingChatModel {

    private final StubChatModel script;
    private volatile long delayMillis;
    private volatile Integer failAfterPieces;
    private volatile RuntimeException failure;
    private final AtomicInteger cancelled = new AtomicInteger();
    private final AtomicInteger streams = new AtomicInteger();

    public StubStreamingChatModel(StubChatModel script) {
        this.script = script;
        script.onReset(this::reset);
    }

    @Override
    public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
        streams.incrementAndGet();
        Integer failAt = failAfterPieces;
        RuntimeException failAs = failure;
        failAfterPieces = null;
        failure = null;
        Thread.ofVirtual().start(() -> {
            ChatResponse response;
            try {
                response = script.doChat(request);
            } catch (RuntimeException e) {
                handler.onError(e);
                return;
            }
            AtomicBoolean stop = new AtomicBoolean();
            StreamingHandle handle = new StreamingHandle() {
                @Override
                public void cancel() {
                    if (stop.compareAndSet(false, true)) {
                        cancelled.incrementAndGet();
                    }
                }

                @Override
                public boolean isCancelled() {
                    return stop.get();
                }
            };
            List<String> pieces = pieces(response.aiMessage().text());
            for (int i = 0; i < pieces.size(); i++) {
                if (failAt != null && i == failAt) {
                    handler.onError(failAs);
                    return;
                }
                pause();
                if (stop.get()) {
                    return;
                }
                handler.onPartialResponse(new PartialResponse(pieces.get(i)), new PartialResponseContext(handle));
                if (stop.get()) {
                    return;
                }
            }
            if (failAt != null && failAt >= pieces.size()) {
                handler.onError(failAs);
                return;
            }
            handler.onCompleteResponse(response);
        });
    }

    /** "Olá mundo" → "Olá ", "mundo". */
    static List<String> pieces(String text) {
        List<String> pieces = new ArrayList<>();
        if (text != null && !text.isEmpty()) {
            for (String piece : text.split("(?<= )")) {
                pieces.add(piece);
            }
        }
        return pieces;
    }

    /** Waits this long before each piece (to test TTFT and disconnection). */
    public void delayBetweenPieces(long millis) {
        this.delayMillis = millis;
    }

    /** The next stream fails with {@code error} after sending {@code pieces} pieces. */
    public void failAfterPieces(int pieces, RuntimeException error) {
        this.failure = error;
        this.failAfterPieces = pieces;
    }

    /** Streams stopped by StreamingHandle.cancel(). */
    public int cancelled() {
        return cancelled.get();
    }

    public int streams() {
        return streams.get();
    }

    void reset() {
        delayMillis = 0;
        failAfterPieces = null;
        failure = null;
        cancelled.set(0);
        streams.set(0);
    }

    private void pause() {
        if (delayMillis > 0) {
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
