package com.agentcore.runs;

import com.agentcore.engine.AgentRunner;
import com.agentcore.engine.RunConfig;
import com.agentcore.engine.RunContext;
import com.agentcore.engine.RunOutcome;
import com.agentcore.memory.ConversationStore;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

class RunWorkerTest {

    @Test
    void unexpectedExceptionEndsTheRunAsFailed() {
        RunStore store = new RunStore();
        ConversationStore conversations = new ConversationStore();
        String threadId = conversations.create();
        AgentRunner exploding = new AgentRunner(conversations, null, null, 10) {
            @Override
            public RunOutcome run(String id, RunConfig config, RunContext ctx) {
                throw new IllegalStateException("boom");
            }
        };
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        RunWorker worker = new RunWorker(store, new ThreadLocks(), conversations, exploding, executor,
                Clock.systemUTC(), Duration.ofSeconds(600));
        store.save(RunStoreTest.run("run_1", threadId, RunStatus.QUEUED));

        worker.execute("run_1");

        Run run = store.find("run_1").orElseThrow();
        assertThat(run.status()).isEqualTo(RunStatus.FAILED);
        assertThat(run.lastError().code()).isEqualTo("server_error");
        assertThat(run.failedAt()).isNotNull();
        executor.shutdownNow();
    }

    @Test
    void runThatIsNoLongerQueuedIsSkipped() {
        RunStore store = new RunStore();
        ConversationStore conversations = new ConversationStore();
        String threadId = conversations.create();
        RunWorker worker = new RunWorker(store, new ThreadLocks(), conversations, null, null, Clock.systemUTC(), Duration.ofSeconds(600));
        store.save(RunStoreTest.run("run_1", threadId, RunStatus.CANCELLED));

        worker.execute("run_1");

        assertThat(store.find("run_1").orElseThrow().status()).isEqualTo(RunStatus.CANCELLED);
    }
}
