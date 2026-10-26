package com.agentcore.runs;

import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RunStoreTest {

    static Run run(String id, String threadId, RunStatus status) {
        return new Run(id, threadId, "asst_1", 1, status, List.of(), null, null, null, null, null, null, null,
                "stub:m", null, List.of(), Map.of(), null, null, null, null, null);
    }

    @Test
    void statusFlags() {
        assertThat(List.of(RunStatus.QUEUED, RunStatus.IN_PROGRESS, RunStatus.REQUIRES_ACTION, RunStatus.CANCELLING))
                .allMatch(RunStatus::isActive);
        assertThat(List.of(RunStatus.COMPLETED, RunStatus.FAILED, RunStatus.CANCELLED, RunStatus.INCOMPLETE, RunStatus.EXPIRED))
                .allMatch(RunStatus::isTerminal);
        assertThat(RunStatus.REQUIRES_ACTION.json()).isEqualTo("requires_action");
    }

    @Test
    void indexesByThreadInCreationOrderAndFindsTheActiveRun() {
        RunStore store = new RunStore();
        store.save(run("run_1", "thread_a", RunStatus.COMPLETED));
        store.save(run("run_2", "thread_a", RunStatus.REQUIRES_ACTION));
        store.save(run("run_3", "thread_b", RunStatus.QUEUED));
        store.save(run("run_1", "thread_a", RunStatus.COMPLETED).withModel("updated"));

        assertThat(store.forThread("thread_a")).extracting(Run::id).containsExactly("run_1", "run_2");
        assertThat(store.find("run_1")).get().extracting(Run::model).isEqualTo("updated");
        assertThat(store.active("thread_a")).get().extracting(Run::id).isEqualTo("run_2");
        assertThat(store.active("thread_c")).isEmpty();
        assertThat(store.all()).hasSize(3);
    }

    @Test
    void cancelFlagPerRun() {
        RunStore store = new RunStore();
        store.save(run("run_1", "thread_a", RunStatus.IN_PROGRESS));
        store.cancelFlag("run_1").set(true);
        assertThat(store.cancelFlag("run_1").get()).isTrue();
    }

    @Test
    void usageIsSummed() {
        RunUsage usage = RunUsage.ZERO.plus(new TokenUsage(4, 6)).plus(new TokenUsage(5, 15)).plus(null);
        assertThat(usage).isEqualTo(new RunUsage(9, 21, 30));
    }
}
