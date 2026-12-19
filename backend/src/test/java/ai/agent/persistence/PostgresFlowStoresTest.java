package ai.agent.persistence;

import ai.agent.flows.Flow;
import ai.agent.flows.FlowConnection;
import ai.agent.flows.FlowExecution;
import ai.agent.flows.FlowGraph;
import ai.agent.flows.FlowVersion;
import ai.agent.flows.InMemoryFlowConnectionStore;
import ai.agent.flows.InMemoryFlowStore;
import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class PostgresFlowStoresTest {

    private static final Clock CLOCK = Clock.systemUTC();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path dir;

    private PostgresDatabase database;

    @BeforeEach
    void emptyDatabase() {
        database = PostgresTestDatabase.fresh();
    }

    private static FlowGraph graph(String tool) {
        return new FlowGraph(new FlowGraph.Trigger(tool, "d", Map.of("type", "object"), new FlowGraph.Position(10, 20)),
                List.of(new FlowGraph.Node("out", "tool-output", JSON.readTree("{\"path\":\"msg.payload\"}"), false,
                        new FlowGraph.Position(300, 20))),
                List.of(new FlowGraph.Edge("trigger", "0", "out")));
    }

    private static Flow flow(String id) {
        FlowGraph g = graph("get_order");
        return new Flow(id, "Orders", graph("get_order_draft"), List.of(new FlowVersion(1, g, 7)), 1,
                JSON.readTree("{\"id\":\"A1\"}"), 5, 6);
    }

    private static FlowConnection connection(String id, String name) {
        return new FlowConnection(id, name, FlowConnection.Type.POSTGRES, null,
                new FlowConnection.Postgres("db.shop.test", 5432, "shop", "reader", FlowConnection.SslMode.REQUIRE),
                "ENCRYPTED", 1, 2);
    }

    private static FlowExecution execution(String id, String flowId, String threadId, FlowExecution.Status status, long startedAt) {
        return new FlowExecution(id, flowId, 1, threadId, "run_1", "call_" + id, status, startedAt, 12, "{\"ok\":true}", null,
                List.of(new FlowExecution.Step("out", "tool-output", null, JSON.readTree("{\"payload\":1}"), null, 1, null)));
    }

    @Test
    void flowComesBackWithDraftVersionsAndPositions() {
        new PostgresFlowStore(database).save(flow("flow_1"));

        Flow reread = new PostgresFlowStore(database).find("flow_1").orElseThrow();

        assertThat(reread).isEqualTo(flow("flow_1"));
        assertThat(reread.publishedToolName()).isEqualTo("get_order");
        assertThat(new PostgresFlowStore(database).delete("flow_1")).isTrue();
        assertThat(new PostgresFlowStore(database).list()).isEmpty();
    }

    @Test
    void aConnectionSavedBeforeProviderAndPoolerReadsWithTheDefaults() {
        database.jdbc().sql("INSERT INTO flow_connections (id, name, created_at, body) VALUES (?, ?, 1, ?::json)")
                .params("fconn_old", "old", """
                        {"id":"fconn_old","name":"old","type":"POSTGRES","postgres":{"host":"db.shop.test","port":5432,
                        "database":"shop","username":"reader","ssl_mode":"REQUIRE","future_field":1},"encrypted_secret":"E","created_at":1,"updated_at":1}
                        """).update();

        FlowConnection.Postgres p = new PostgresFlowConnectionStore(database).find("fconn_old").orElseThrow().postgres();

        assertThat(p.provider()).isEqualTo(FlowConnection.Provider.POSTGRES);
        assertThat(p.transactionPooler()).isFalse();
    }

    @Test
    void aSupabaseConnectionBehindThePoolerComesBack() {
        FlowConnection c = new FlowConnection("fconn_sb", "sb", FlowConnection.Type.POSTGRES, null,
                new FlowConnection.Postgres("aws-0-sa-east-1.pooler.supabase.com", 6543, "postgres", "postgres.abcd",
                        FlowConnection.SslMode.REQUIRE, FlowConnection.Provider.SUPABASE, true), "E", 1, 2);
        new PostgresFlowConnectionStore(database).save(c);

        assertThat(new PostgresFlowConnectionStore(database).find("fconn_sb")).contains(c);
    }

    @Test
    void connectionKeepsTheEncryptedSecret() {
        new PostgresFlowConnectionStore(database).save(connection("fconn_1", "shop-db"));

        assertThat(new PostgresFlowConnectionStore(database).find("fconn_1")).contains(connection("fconn_1", "shop-db"));
    }

    @Test
    void executionsAreListedAndFoundByToolCall() {
        new PostgresFlowStore(database).save(flow("flow_1"));
        PostgresFlowExecutionStore store = new PostgresFlowExecutionStore(database);
        store.save(execution("fexec_1", "flow_1", null, FlowExecution.Status.SUCCESS, 100));
        store.save(execution("fexec_2", "flow_1", null, FlowExecution.Status.ERROR, 200));

        assertThat(store.list("flow_1", false, 10)).extracting(FlowExecution::id).containsExactly("fexec_2", "fexec_1");
        assertThat(store.list("flow_1", true, 10)).extracting(FlowExecution::id).containsExactly("fexec_2");
        assertThat(store.find("flow_1", "fexec_1")).contains(execution("fexec_1", "flow_1", null, FlowExecution.Status.SUCCESS, 100));
        assertThat(store.findByToolCall("run_1", "call_fexec_2")).isPresent();
        assertThat(store.deleteStartedBefore(150)).isEqualTo(1);
    }

    @Test
    void executionsGoAwayWithTheirThreadAndTheirFlow() {
        new PostgresFlowStore(database).save(flow("flow_1"));
        PostgresConversationStore conversations = new PostgresConversationStore(database, CLOCK);
        String thread = conversations.create();
        PostgresFlowExecutionStore store = new PostgresFlowExecutionStore(database);
        store.save(execution("fexec_1", "flow_1", thread, FlowExecution.Status.SUCCESS, 1));
        store.save(execution("fexec_2", "flow_1", null, FlowExecution.Status.SUCCESS, 2));

        conversations.delete(thread);
        assertThat(store.list("flow_1", false, 10)).extracting(FlowExecution::id).containsExactly("fexec_2");

        new PostgresFlowStore(database).delete("flow_1");
        assertThat(store.list("flow_1", false, 10)).isEmpty();
    }

    @Test
    void firstStartImportsFlowsAndConnectionsFromTheFiles() {
        new InMemoryFlowStore(dir.toString(), CLOCK).save(flow("flow_1"));
        new InMemoryFlowConnectionStore(dir.toString(), CLOCK).save(connection("fconn_1", "shop-db"));

        new FileImporter(database, dir.toString(), CLOCK).importIfEmpty();

        assertThat(new PostgresFlowStore(database).find("flow_1")).contains(flow("flow_1"));
        assertThat(new PostgresFlowConnectionStore(database).find("fconn_1")).contains(connection("fconn_1", "shop-db"));
    }

    @Test
    void importDoesNotOverwriteATableWithData() {
        new PostgresFlowStore(database).save(flow("flow_db"));
        new InMemoryFlowStore(dir.toString(), CLOCK).save(flow("flow_file"));

        new FileImporter(database, dir.toString(), CLOCK).importIfEmpty();

        assertThat(new PostgresFlowStore(database).list()).extracting(Flow::id).containsExactly("flow_db");
    }
}
