package ai.agent.runs;

import ai.agent.assistants.AssistantTool;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.ToolCall;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What every {@link RunStore} does, whatever the storage. Runs belong to threads created in
 * {@link #conversations()}; {@link #reopen()} reads the same data through a new instance.
 */
public abstract class RunStoreContract {

    protected RunStore store;
    protected String threadA;
    protected String threadB;

    /** An empty store, with {@link #conversations()} emptied too. */
    protected abstract RunStore fresh();

    protected abstract RunStore reopen();

    protected abstract ConversationStore conversations();

    @BeforeEach
    void open() {
        store = fresh();
        threadA = conversations().create();
        threadB = conversations().create();
    }

    static Run run(String id, String threadId, RunStatus status) {
        return new Run(id, threadId, "asst_1", 1, status, List.of(), null, null, null, null, null, null, null,
                "stub:m", null, List.of(), Map.of(), null, null, null, null, null);
    }

    @Test
    void findsTheRunsOfASourceNewestFirstByAssistantAndPage() {
        Map<String, String> playground = Map.of("source", "playground");
        store.save(run("run_p1", threadA, RunStatus.COMPLETED).withMetadata(playground));
        store.save(run("run_v1", threadA, RunStatus.COMPLETED));
        store.save(run("run_p2", threadB, RunStatus.FAILED).withMetadata(playground).withAssistantId("asst_2"));
        store.save(run("run_p3", threadA, RunStatus.COMPLETED).withMetadata(playground).withAssistantId(null));
        store.save(run("run_p1", threadA, RunStatus.COMPLETED).withMetadata(playground).withModel("updated"));

        RunStore reopened = reopen();
        assertThat(reopened.bySource("playground", null, false, null, 10)).extracting(Run::id).containsExactly("run_p3", "run_p2", "run_p1");
        assertThat(reopened.bySource("playground", "asst_1", false, null, 10)).extracting(Run::id).containsExactly("run_p1");
        assertThat(reopened.bySource("playground", null, true, null, 10)).extracting(Run::id).containsExactly("run_p3");
        assertThat(reopened.bySource("playground", null, false, null, 2)).extracting(Run::id).containsExactly("run_p3", "run_p2");
        assertThat(reopened.bySource("playground", null, false, "run_p2", 10)).extracting(Run::id).containsExactly("run_p1");
        assertThat(reopened.bySource("other", null, false, null, 10)).isEmpty();
    }

    @Test
    void indexesByThreadInCreationOrderAndFindsTheActiveRun() {
        store.save(run("run_1", threadA, RunStatus.COMPLETED));
        store.save(run("run_2", threadA, RunStatus.REQUIRES_ACTION));
        store.save(run("run_3", threadB, RunStatus.QUEUED));
        store.save(run("run_1", threadA, RunStatus.COMPLETED).withModel("updated"));

        RunStore reopened = reopen();
        assertThat(reopened.forThread(threadA)).extracting(Run::id).containsExactly("run_1", "run_2");
        assertThat(reopened.find("run_1")).get().extracting(Run::model).isEqualTo("updated");
        assertThat(reopened.active(threadA)).get().extracting(Run::id).isEqualTo("run_2");
        assertThat(reopened.active("thread_none")).isEmpty();
        assertThat(reopened.all()).extracting(Run::id).containsExactlyInAnyOrder("run_1", "run_2", "run_3");
        assertThat(reopened.find("run_none")).isEmpty();
    }

    @Test
    void everyFieldRoundTrips() {
        Run full = new Run("run_full", threadA, "asst_9", 1_793_000_000L, RunStatus.REQUIRES_ACTION,
                List.of(new ToolCall("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}")),
                new Run.LastError("rate_limit_exceeded", "Slow down."), 1_793_000_600L, 1_793_000_001L, null, null, null,
                "max_tokens", "openai:gpt-5.4-mini", "Be brief.",
                List.of(AssistantTool.function("get_order_status", "Order status",
                        Map.of("type", "object", "properties", Map.of("order_id", Map.of("type", "string"))), true)),
                Map.of("user", "u-1"), new RunUsage(3, 4, 7), 0.2, 0.9,
                JsonMapper.builder().build().readTree("{\"type\":\"function\",\"function\":{\"name\":\"get_order_status\"}}"),
                false);
        store.save(full);

        assertThat(reopen().find("run_full")).contains(full);
    }

    @Test
    void withStatusFilters() {
        store.save(run("run_1", threadA, RunStatus.IN_PROGRESS));
        store.save(run("run_2", threadA, RunStatus.COMPLETED));
        store.save(run("run_3", threadB, RunStatus.QUEUED));

        assertThat(reopen().withStatus(RunStatus.QUEUED, RunStatus.IN_PROGRESS)).extracting(Run::id).containsExactlyInAnyOrder("run_1", "run_3");
        assertThat(store.withStatus(RunStatus.EXPIRED)).isEmpty();
    }

    @Test
    void cancelSignalPerRunUntilItEnds() {
        store.save(run("run_1", threadA, RunStatus.IN_PROGRESS));
        store.cancelSignal("run_1").cancel();
        store.save(run("run_1", threadA, RunStatus.CANCELLING));

        assertThat(store.cancelSignal("run_1").isCancelled()).isTrue();
        assertThat(store.cancelSignal("run_2").isCancelled()).isFalse();

        store.save(run("run_1", threadA, RunStatus.CANCELLED));
        assertThat(store.cancelSignal("run_1").isCancelled()).isFalse();
    }
}
