package ai.agent.flows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import static ai.agent.flows.TestFlows.graph;
import static ai.agent.flows.TestFlows.node;
import static org.assertj.core.api.Assertions.assertThat;

/** Which flow and trigger a function of an assistant names (design D3 of flow-tool-sync). */
class FlowToolDeclarationTest {

    @TempDir
    Path dataDir;

    private static FlowGraph flowGraph(String tool, String description) {
        FlowGraph g = graph(tool, List.of(node("out", "tool-output", "{}")), List.of(TestFlows.edge("trigger", "0", "out")));
        return new FlowGraph(new FlowGraph.Trigger(tool, description, g.trigger().parameters(), null), g.nodes(), g.edges());
    }

    private static Flow flow(String id, FlowGraph draft, List<FlowVersion> versions, Integer published, long updatedAt) {
        return new Flow(id, null, draft, versions, published, null, 1, updatedAt);
    }

    private FlowService service(Flow... flows) {
        InMemoryFlowStore store = new InMemoryFlowStore(dataDir.toString(), Clock.systemUTC());
        for (Flow f : flows) {
            store.save(f);
        }
        return new FlowService(store, null, null, null, null, null, null, null, Clock.systemUTC());
    }

    private FlowToolExecutor executor(FlowService flows, boolean enabled) {
        FlowSettings d = FlowSettings.defaults();
        FlowSettings settings = new FlowSettings(enabled, d.allowedHosts(), d.env(), d.executionRetention(), d.maxConcurrent(), d.timeout(),
                d.maxSteps(), d.maxMsgBytes(), d.httpMaxBytes(), d.httpTimeout(), d.postgresStatementTimeout(), d.postgresMaxRows(),
                d.memoryExecutions());
        return new FlowToolExecutor(settings, flows, null, null);
    }

    @Test
    void aPublishedFlowIsDeclaredByItsPublishedTriggerEvenWithARenamedDraft() {
        Flow f = flow("flow_1", flowGraph("consultar_pedido", "draft"), List.of(new FlowVersion(1, flowGraph("buscar_pedido", "v1"), 1)), 1, 5);
        assertThat(f.toolName()).isEqualTo("buscar_pedido");
        FlowToolExecutor tools = executor(service(f), true);

        assertThat(tools.isFlow("buscar_pedido")).isTrue();
        assertThat(tools.isDraftFlow("buscar_pedido")).isFalse();
        assertThat(tools.isDraftFlow("consultar_pedido")).isFalse();
        assertThat(tools.definitionOf("buscar_pedido")).get().satisfies(t -> assertThat(t.description()).isEqualTo("v1"));
        assertThat(tools.definitionOf("consultar_pedido")).isEmpty();
    }

    @Test
    void aFlowNeverPublishedIsDeclaredByItsDraft() {
        FlowToolExecutor tools = executor(service(flow("flow_1", flowGraph("consultar_pedido", "draft"), List.of(), null, 5)), true);

        assertThat(tools.isFlow("consultar_pedido")).isFalse();
        assertThat(tools.isDraftFlow("consultar_pedido")).isTrue();
        assertThat(tools.definitionOf("consultar_pedido")).get().satisfies(t -> assertThat(t.description()).isEqualTo("draft"));
    }

    @Test
    void anUnpublishedFlowKeepsTheTriggerOfItsLastVersion() {
        Flow f = flow("flow_1", flowGraph("novo_nome", "draft"), List.of(new FlowVersion(1, flowGraph("consultar_pedido", "v1"), 1),
                new FlowVersion(2, flowGraph("consultar_pedido", "v2"), 2)), null, 5);
        FlowToolExecutor tools = executor(service(f), true);

        assertThat(tools.isDraftFlow("consultar_pedido")).isTrue();
        assertThat(tools.isDraftFlow("novo_nome")).isFalse();
        assertThat(tools.definitionOf("consultar_pedido")).get().satisfies(t -> assertThat(t.description()).isEqualTo("v2"));
    }

    @Test
    void thePublishedFlowWinsThenTheMostRecentDraft() {
        Flow older = flow("flow_1", flowGraph("consultar_pedido", "older"), List.of(), null, 5);
        Flow newer = flow("flow_2", flowGraph("consultar_pedido", "newer"), List.of(), null, 9);
        assertThat(executor(service(older, newer), true).definitionOf("consultar_pedido")).get()
                .satisfies(t -> assertThat(t.description()).isEqualTo("newer"));

        Flow published = flow("flow_3", flowGraph("consultar_pedido", "pub"), List.of(new FlowVersion(1, flowGraph("consultar_pedido", "pub"), 1)), 1, 1);
        FlowToolExecutor tools = executor(service(older, newer, published), true);
        assertThat(tools.definitionOf("consultar_pedido")).get().satisfies(t -> assertThat(t.description()).isEqualTo("pub"));
        assertThat(tools.isDraftFlow("consultar_pedido")).isFalse();
    }

    @Test
    void withFlowsOffNothingIsAFlow() {
        FlowToolExecutor tools = executor(service(flow("flow_1", flowGraph("consultar_pedido", "draft"), List.of(), null, 5)), false);
        assertThat(tools.isDraftFlow("consultar_pedido")).isFalse();
        assertThat(tools.definitionOf("consultar_pedido")).isEmpty();
        assertThat(tools.isDraftFlow("outro")).isFalse();
    }
}
