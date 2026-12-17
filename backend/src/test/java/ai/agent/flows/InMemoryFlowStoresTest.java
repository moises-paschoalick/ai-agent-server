package ai.agent.flows;

import ai.agent.memory.ConversationStore;
import ai.agent.memory.InMemoryConversationStore;
import ai.agent.memory.ThreadDeletionConversationStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static ai.agent.flows.TestFlows.*;
import static org.assertj.core.api.Assertions.assertThat;

class InMemoryFlowStoresTest {

    @TempDir
    Path dir;

    private final Clock clock = Clock.systemUTC();

    @Test
    void flowsSurviveARestartThroughTheFile() {
        InMemoryFlowStore store = new InMemoryFlowStore(dir.toString(), clock);
        FlowGraph graph = graph("get_order", List.of(node("out", "tool-output", "{}")), List.of(edge("trigger", "0", "out")));
        Flow published = new Flow("flow_1", "Orders", graph, List.of(new FlowVersion(1, graph, 5)), 1, json("{\"id\":\"A1\"}"), 1, 2);
        store.save(published);

        Flow reread = new InMemoryFlowStore(dir.toString(), clock).find("flow_1").orElseThrow();

        assertThat(reread).isEqualTo(published);
        assertThat(reread.publishedToolName()).isEqualTo("get_order");
        assertThat(new InMemoryFlowStore(dir.toString(), clock).delete("flow_1")).isTrue();
    }

    @Test
    void connectionsAreStoredWithTheSecretAsGiven() throws Exception {
        InMemoryFlowConnectionStore store = new InMemoryFlowConnectionStore(dir.toString(), clock);
        FlowConnection c = new FlowConnection("fconn_1", "shop", FlowConnection.Type.HTTP,
                new FlowConnection.Http("https://api.shop.test", FlowConnection.AuthType.BEARER, null, null, Map.of("Accept", "application/json")),
                null, "ENCRYPTED", 1, 1);
        store.save(c);

        assertThat(new InMemoryFlowConnectionStore(dir.toString(), clock).find("fconn_1")).contains(c);
        assertThat(Files.readString(dir.resolve(InMemoryFlowConnectionStore.FILE_NAME))).contains("ENCRYPTED");
    }

    @Test
    void aPostgresConnectionSavedBeforeProviderAndPoolerReadsWithTheDefaults() throws Exception {
        // As written before the change, plus a field from a newer version: both must read
        Files.writeString(dir.resolve(InMemoryFlowConnectionStore.FILE_NAME), """
                [{"id":"fconn_old","name":"old","type":"POSTGRES","postgres":{"host":"db.shop.test","port":5432,
                "database":"shop","username":"reader","ssl_mode":"REQUIRE","future_field":1},
                "encrypted_secret":"ENCRYPTED","created_at":1,"updated_at":1}]
                """);

        FlowConnection.Postgres p = new InMemoryFlowConnectionStore(dir.toString(), clock).find("fconn_old").orElseThrow().postgres();

        assertThat(p.provider()).isEqualTo(FlowConnection.Provider.POSTGRES);
        assertThat(p.transactionPooler()).isFalse();
        assertThat(p.host()).isEqualTo("db.shop.test");
    }

    @Test
    void executionsKeepOnlyTheNewest() {
        InMemoryFlowExecutionStore store = new InMemoryFlowExecutionStore(2);
        store.save(execution("e1", "flow_1", null, FlowExecution.Status.SUCCESS, 1));
        store.save(execution("e2", "flow_1", null, FlowExecution.Status.ERROR, 2));
        store.save(execution("e3", "flow_1", null, FlowExecution.Status.SUCCESS, 3));

        assertThat(store.list("flow_1", false, 10)).extracting(FlowExecution::id).containsExactly("e3", "e2");
        assertThat(store.list("flow_1", true, 10)).extracting(FlowExecution::id).containsExactly("e2");
        assertThat(store.find("flow_1", "e1")).isEmpty();
    }

    @Test
    void executionsAreFoundByToolCallAndDeletedByAge() {
        InMemoryFlowExecutionStore store = new InMemoryFlowExecutionStore(10);
        store.save(execution("e1", "flow_1", "thread_a", FlowExecution.Status.SUCCESS, 100));
        store.save(execution("e2", "flow_1", null, FlowExecution.Status.SUCCESS, 200));

        assertThat(store.findByToolCall("run_1", "call_e1")).isPresent();
        assertThat(store.findByToolCall("run_1", "call_other")).isEmpty();
        assertThat(store.deleteStartedBefore(150)).isEqualTo(1);
        assertThat(store.list("flow_1", false, 10)).extracting(FlowExecution::id).containsExactly("e2");
    }

    @Test
    void deletingAThreadDeletesItsExecutions() {
        InMemoryFlowExecutionStore executions = new InMemoryFlowExecutionStore(10);
        ConversationStore conversations = new ThreadDeletionConversationStore(new InMemoryConversationStore(), executions::deleteThread);
        String thread = conversations.create();
        executions.save(execution("e1", "flow_1", thread, FlowExecution.Status.SUCCESS, 1));
        executions.save(execution("e2", "flow_1", "thread_other", FlowExecution.Status.SUCCESS, 2));

        conversations.delete(thread);

        assertThat(executions.list("flow_1", false, 10)).extracting(FlowExecution::id).containsExactly("e2");
    }
}
