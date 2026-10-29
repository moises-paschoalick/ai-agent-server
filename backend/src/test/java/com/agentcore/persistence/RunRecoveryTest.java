package com.agentcore.persistence;

import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.InMemoryConversationStore;
import com.agentcore.memory.StoredMessage;
import com.agentcore.memory.ToolCall;
import com.agentcore.runs.InMemoryRunStore;
import com.agentcore.runs.Run;
import com.agentcore.runs.RunStatus;
import com.agentcore.runs.RunStore;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RunRecoveryTest {

    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(1_800_000_000L), ZoneOffset.UTC);

    private final RunStore runs = new InMemoryRunStore();
    private final ConversationStore conversations = new InMemoryConversationStore();

    private static Run run(String id, String threadId, RunStatus status) {
        return new Run(id, threadId, "asst_1", 1, status, List.of(), null, null, null, null, null, null, null,
                "stub:m", null, List.of(), Map.of(), null, null, null, null, null);
    }

    @Test
    void activeRunsWithoutWorkerAreClosedAndRequiresActionIsKept() {
        String working = conversations.create();
        conversations.append(working, StoredMessage.assistantToolCalls(working, "",
                List.of(new ToolCall("call_1", "calculate", "{}")), "t1", "run_progress", "asst_1"));
        runs.save(run("run_progress", working, RunStatus.IN_PROGRESS));
        runs.save(run("run_queued", conversations.create(), RunStatus.QUEUED));
        runs.save(run("run_cancelling", conversations.create(), RunStatus.CANCELLING));
        runs.save(run("run_waiting", conversations.create(), RunStatus.REQUIRES_ACTION));
        runs.save(run("run_done", conversations.create(), RunStatus.COMPLETED));

        assertThat(new RunRecovery(runs, conversations, CLOCK).recover()).isEqualTo(3);

        assertThat(runs.find("run_progress")).get().satisfies(r -> {
            assertThat(r.status()).isEqualTo(RunStatus.FAILED);
            assertThat(r.failedAt()).isEqualTo(1_800_000_000L);
            assertThat(r.lastError()).isEqualTo(new Run.LastError("server_error",
                    "The server restarted while the run was in progress."));
        });
        assertThat(runs.find("run_queued")).get().extracting(Run::status).isEqualTo(RunStatus.FAILED);
        assertThat(runs.find("run_cancelling")).get().extracting(Run::status).isEqualTo(RunStatus.CANCELLED);
        assertThat(runs.find("run_waiting")).get().extracting(Run::status).isEqualTo(RunStatus.REQUIRES_ACTION);
        assertThat(runs.find("run_done")).get().extracting(Run::status).isEqualTo(RunStatus.COMPLETED);
        assertThat(conversations.pendingToolCalls(working)).isEmpty();
        assertThat(conversations.messages(working).getLast().content()).isEqualTo(RunRecovery.INTERRUPTED_RESULT);
    }
}
