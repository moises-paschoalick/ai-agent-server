package ai.agent.llm;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class CancelSignalTest {

    private final CancelSignal signal = new CancelSignal();
    private final AtomicInteger runs = new AtomicInteger();

    @Test
    void runsTheActionOnceWhenCancelled() {
        signal.onCancel(runs::incrementAndGet);
        assertThat(runs).hasValue(0);

        signal.cancel();
        signal.cancel();

        assertThat(signal.isCancelled()).isTrue();
        assertThat(runs).hasValue(1);
    }

    @Test
    void runsTheActionRightAwayWhenAlreadyCancelled() {
        signal.cancel();
        signal.onCancel(runs::incrementAndGet).close();
        assertThat(runs).hasValue(1);
    }

    @Test
    void aClosedRegistrationIsNotRun() {
        Runnable action = runs::incrementAndGet;
        signal.onCancel(action).close();
        signal.onCancel(action);

        signal.cancel();

        assertThat(runs).hasValue(1);
    }

    @RepeatedTest(50)
    void registeringWhileAnotherThreadCancelsRunsTheActionOnce() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        Thread canceller = Thread.ofVirtual().start(() -> {
            try {
                go.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            signal.cancel();
        });
        go.countDown();
        signal.onCancel(runs::incrementAndGet);
        canceller.join();

        assertThat(runs).hasValue(1);
    }
}
