package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builders shared by the flow tests. */
final class TestFlows {

    static final JsonMapper JSON = JsonMapper.builder().build();

    private TestFlows() {
    }

    static JsonNode json(String text) {
        return JSON.readTree(text);
    }

    static Map<String, Object> schema(String json) {
        @SuppressWarnings("unchecked")
        Map<String, Object> map = JSON.readValue(json, LinkedHashMap.class);
        return map;
    }

    static FlowGraph.Trigger trigger(String name) {
        return new FlowGraph.Trigger(name, "Looks up an order",
                schema("{\"type\":\"object\",\"properties\":{\"id\":{\"type\":\"string\"}},\"required\":[\"id\"]}"), null);
    }

    static FlowGraph.Node node(String id, String type, String config) {
        return new FlowGraph.Node(id, type, json(config), false, null);
    }

    static FlowGraph.Node nodeWithErrorPort(String id, String type, String config) {
        return new FlowGraph.Node(id, type, json(config), true, null);
    }

    static FlowGraph.Edge edge(String source, String port, String target) {
        return new FlowGraph.Edge(source, port, target);
    }

    static FlowGraph graph(String tool, List<FlowGraph.Node> nodes, List<FlowGraph.Edge> edges) {
        return new FlowGraph(trigger(tool), nodes, edges);
    }

    static final java.util.Set<String> ENV = java.util.Set.of("STORE_URL");

    static Expressions expressions() {
        return new Expressions(ENV, Map.of("STORE_URL", "https://shop.test")::get);
    }

    static FlowNodeRegistry registry(FlowNodeType... extra) {
        java.util.List<FlowNodeType> types = new java.util.ArrayList<>(List.of(new SetNode(), new SwitchNode(), new ToolOutputNode()));
        types.addAll(List.of(extra));
        return new FlowNodeRegistry(types);
    }

    static NodeContext context(String nodeId) {
        java.time.Clock clock = java.time.Clock.systemUTC();
        return new NodeContext(nodeId, clock.instant().plusSeconds(30), () -> false, expressions(), clock, new ExecutionSecrets());
    }

    static tools.jackson.databind.node.ObjectNode msg(String json) {
        return (tools.jackson.databind.node.ObjectNode) json(json);
    }

    static Flow flow(String id, FlowGraph draft) {
        return new Flow(id, "Order lookup", draft, List.of(), null, null, 1, 1);
    }

    static FlowExecution execution(String id, String flowId, String threadId, FlowExecution.Status status, long startedAt) {
        return new FlowExecution(id, flowId, 1, threadId, threadId == null ? null : "run_1", threadId == null ? null : "call_" + id,
                status, startedAt, 10, "{}", null, List.of());
    }
}
