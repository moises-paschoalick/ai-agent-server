package ai.agent.llm;

import java.util.ArrayList;
import java.util.List;

/**
 * Asks an execution to stop: the user stopped or cancelled the run, or the reader of its stream is gone.
 * Whoever waits registers with {@link #onCancel} to be told at once, instead of checking now and then.
 */
public final class CancelSignal {

    /** Undoes an {@link #onCancel}. */
    @FunctionalInterface
    public interface Registration extends AutoCloseable {

        @Override
        void close();
    }

    private final List<Runnable> actions = new ArrayList<>();
    private boolean cancelled;

    public void cancel() {
        List<Runnable> waiting;
        synchronized (this) {
            if (cancelled) {
                return;
            }
            cancelled = true;
            waiting = List.copyOf(actions);
            actions.clear();
        }
        waiting.forEach(Runnable::run);
    }

    public synchronized boolean isCancelled() {
        return cancelled;
    }

    /** Runs {@code action} once, on the thread that cancels; right now when already cancelled. */
    public Registration onCancel(Runnable action) {
        // Its own object, so registering the same action twice removes only one
        Runnable entry = action::run;
        synchronized (this) {
            if (!cancelled) {
                actions.add(entry);
                return () -> remove(entry);
            }
        }
        entry.run();
        return () -> { };
    }

    private synchronized void remove(Runnable entry) {
        actions.removeIf(a -> a == entry);
    }
}
