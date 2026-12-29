package ai.agent.runs;

import ai.agent.assistants.AssistantTool;
import ai.agent.assistants.FileSearch;
import ai.agent.assistants.McpItem;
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

    private static RunStore.OriginQuery query(String origin, String assistantId, boolean none, String caller, String before, int limit) {
        return new RunStore.OriginQuery(origin, assistantId, none, caller, before, limit);
    }

    private static List<String> ids(List<Run> runs) {
        return runs.stream().map(Run::id).toList();
    }

    @Test
    void findsTheRunsOfAnOriginNewestFirstByAssistantKeyAndPage() {
        Map<String, String> playground = Map.of("source", "playground");
        // Stored before the origin existed: a /chat run (playground by its metadata) and a /v1 one (in no list)
        store.save(run("run_old", threadA, RunStatus.COMPLETED).withMetadata(playground));
        store.save(run("run_v1old", threadA, RunStatus.COMPLETED));
        store.save(run("run_p1", threadA, RunStatus.COMPLETED).withMetadata(playground)
                .withOrigin(Run.ORIGIN_PLAYGROUND).withEntry(Run.ENTRY_CHAT).withCaller("pppppppppppp"));
        store.save(run("run_a1", threadB, RunStatus.COMPLETED).withMetadata(playground)
                .withOrigin(Run.ORIGIN_API).withEntry(Run.ENTRY_CHAT).withCaller("aaaaaaaaaaaa"));
        store.save(run("run_c1", threadB, RunStatus.COMPLETED).withOrigin(Run.ORIGIN_CHANNEL).withEntry(Run.ENTRY_V1));
        store.save(run("run_a2", threadA, RunStatus.FAILED).withAssistantId("asst_2")
                .withOrigin(Run.ORIGIN_API).withEntry(Run.ENTRY_V1).withCaller("bbbbbbbbbbbb"));
        store.save(run("run_p2", threadA, RunStatus.COMPLETED).withAssistantId(null).withMetadata(playground)
                .withOrigin(Run.ORIGIN_PLAYGROUND).withEntry(Run.ENTRY_CHAT));
        store.save(run("run_a1", threadB, RunStatus.COMPLETED).withMetadata(playground)
                .withOrigin(Run.ORIGIN_API).withEntry(Run.ENTRY_CHAT).withCaller("aaaaaaaaaaaa").withModel("updated"));

        RunStore reopened = reopen();
        String pg = Run.ORIGIN_PLAYGROUND;
        String api = Run.ORIGIN_API;
        assertThat(ids(reopened.byOrigin(query(pg, null, false, null, null, 10)))).containsExactly("run_p2", "run_p1", "run_old");
        assertThat(ids(reopened.byOrigin(query(api, null, false, null, null, 10)))).containsExactly("run_a2", "run_a1");
        assertThat(ids(reopened.byOrigin(query(Run.ORIGIN_CHANNEL, null, false, null, null, 10)))).containsExactly("run_c1");
        assertThat(ids(reopened.byOrigin(query(api, "asst_1", false, null, null, 10)))).containsExactly("run_a1");
        assertThat(ids(reopened.byOrigin(query(pg, null, true, null, null, 10)))).containsExactly("run_p2");
        assertThat(ids(reopened.byOrigin(query(api, null, false, "bbbbbbbbbbbb", null, 10)))).containsExactly("run_a2");
        assertThat(ids(reopened.byOrigin(query(api, null, false, "cccccccccccc", null, 10)))).isEmpty();
        assertThat(ids(reopened.byOrigin(query(pg, null, false, null, null, 2)))).containsExactly("run_p2", "run_p1");
        assertThat(ids(reopened.byOrigin(query(pg, null, false, null, "run_p1", 10)))).containsExactly("run_old");
        assertThat(ids(reopened.byOrigin(query(api, null, false, null, "run_a2", 10)))).containsExactly("run_a1");
        assertThat(reopened.byOrigin(query(api, null, false, null, null, 10)).get(1).model()).isEqualTo("updated");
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
                false, Run.ORIGIN_API, Run.ENTRY_V1, "0123456789ab", "msg_1",
                new FileSearch(true, 8, 0.4, "auto", List.of("vs_a", "vs_b")), List.of(new McpItem("exa", "mcps_1", List.of("search"))));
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
