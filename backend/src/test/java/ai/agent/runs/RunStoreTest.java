package ai.agent.runs;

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
    void aChatRunIsKnownByItsEntryAndAnOldOneByItsMetadata() {
        Map<String, String> playground = Map.of("source", "playground");
        Run old = run("run_1", "thread_1", RunStatus.COMPLETED).withMetadata(playground);
        assertThat(PlaygroundRuns.isPlayground(old)).isTrue();
        assertThat(PlaygroundRuns.isPlayground(old.withEntry(Run.ENTRY_CHAT).withMetadata(Map.of()))).isTrue();
        // A /v1 client can send the metadata, not the entry
        assertThat(PlaygroundRuns.isPlayground(old.withEntry(Run.ENTRY_V1))).isFalse();
        assertThat(PlaygroundRuns.isPlayground(run("run_2", "thread_1", RunStatus.COMPLETED))).isFalse();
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
    void usageIsSummed() {
        RunUsage usage = RunUsage.ZERO.plus(new TokenUsage(4, 6)).plus(new TokenUsage(5, 15)).plus(null);
        assertThat(usage).isEqualTo(new RunUsage(9, 21, 30));
    }
}
