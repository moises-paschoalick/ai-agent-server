package ai.agent.llm;

import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.PartialResponse;
import dev.langchain4j.model.chat.response.PartialResponseContext;
import dev.langchain4j.model.chat.response.PartialThinking;
import dev.langchain4j.model.chat.response.PartialThinkingContext;
import dev.langchain4j.model.chat.response.PartialToolCall;
import dev.langchain4j.model.chat.response.PartialToolCallContext;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.chat.response.StreamingHandle;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * One streamed call to a model, waited for by the caller. It ends when the model finishes or fails, as soon as the
 * call is cancelled, or when nothing arrives for {@code timeout}. The connection is closed with the handle the
 * provider gives on the first piece; when the call ended before it, the first piece that arrives closes it.
 */
final class ModelStream implements StreamingChatResponseHandler {

    private final Consumer<String> onDelta;
    private final CancelSignal cancel;
    private final CompletableFuture<ChatResponse> done = new CompletableFuture<>();
    private volatile StreamingHandle handle;
    private volatile long lastActivity;

    ModelStream(Consumer<String> onDelta, CancelSignal cancel) {
        this.onDelta = onDelta;
        this.cancel = cancel;
    }

    /** Whether the model sent anything: after it, the call cannot be repeated. */
    boolean started() {
        return handle != null;
    }

    ChatResponse run(StreamingChatModel model, ChatRequest request, Duration timeout) {
        lastActivity = System.nanoTime();
        try (CancelSignal.Registration ignored = cancel.onCancel(() -> stop(new StreamCancelledException()))) {
            if (!done.isDone()) {
                model.chat(request, this);
            }
            return await(timeout);
        } finally {
            // A piece being handed over on the provider's thread ends before the caller goes on
            synchronized (this) {
                lastActivity = System.nanoTime();
            }
        }
    }

    private ChatResponse await(Duration timeout) {
        while (true) {
            try {
                if (timeout == null) {
                    return done.get();
                }
                long left = timeout.toNanos() - (System.nanoTime() - lastActivity);
                if (left <= 0) {
                    stop(new TimeoutException("Nothing arrived from the model for " + timeout.toSeconds() + " s."));
                }
                return done.get(Math.max(left, 1), TimeUnit.NANOSECONDS);
            } catch (java.util.concurrent.TimeoutException e) {
                // Something may have arrived meanwhile: the loop looks at the time of the last piece again
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                stop(new StreamCancelledException());
                throw new StreamCancelledException();
            } catch (ExecutionException e) {
                throw unwrapped(e.getCause());
            }
        }
    }

    private static RuntimeException unwrapped(Throwable cause) {
        if (cause instanceof Error error) {
            throw error;
        }
        return cause instanceof RuntimeException runtime ? runtime : new IllegalStateException(cause);
    }

    private void stop(RuntimeException reason) {
        if (done.completeExceptionally(reason) && handle != null) {
            handle.cancel();
        }
    }

    /** False when the call is over, and its connection is closed. */
    private boolean goesOn(StreamingHandle current) {
        handle = current;
        lastActivity = System.nanoTime();
        if (done.isDone()) {
            current.cancel();
            return false;
        }
        return true;
    }

    @Override
    public synchronized void onPartialResponse(PartialResponse partial, PartialResponseContext context) {
        if (!goesOn(context.streamingHandle()) || partial.text() == null || partial.text().isEmpty()) {
            return;
        }
        try {
            onDelta.accept(partial.text());
        } catch (RuntimeException e) {
            // The reader is gone
            stop(new StreamCancelledException());
            cancel.cancel();
        }
    }

    @Override
    public void onPartialThinking(PartialThinking partial, PartialThinkingContext context) {
        goesOn(context.streamingHandle());
    }

    @Override
    public void onPartialToolCall(PartialToolCall partial, PartialToolCallContext context) {
        goesOn(context.streamingHandle());
    }

    @Override
    public void onCompleteResponse(ChatResponse response) {
        done.complete(response);
    }

    @Override
    public void onError(Throwable error) {
        done.completeExceptionally(error);
    }
}
