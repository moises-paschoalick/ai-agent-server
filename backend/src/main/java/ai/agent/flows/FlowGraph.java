package ai.agent.flows;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.List;
import java.util.Map;

/**
 * The graph of a flow, as the API sends and stores it. The trigger is the node with the fixed id {@value #TRIGGER}:
 * it is not in {@code nodes}, and {@code trigger} holds the tool it defines. Edges leave a port of a node:
 * a number from 0, or {@value #ERROR_PORT}.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FlowGraph(Trigger trigger, List<Node> nodes, List<Edge> edges) {

    public static final String TRIGGER = "trigger";
    public static final String ERROR_PORT = "error";

    public FlowGraph {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        edges = edges == null ? List.of() : List.copyOf(edges);
    }

    /** The tool of the flow: name, description and JSON Schema of the arguments. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Trigger(String name, String description, Map<String, Object> parameters, Position position) {}

    /** {@code position}: only for the editor; the engine ignores it. {@code errorPort} left out is false. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Node(String id, String type, JsonNode config, Boolean errorPort, Position position) {

        public Node {
            errorPort = Boolean.TRUE.equals(errorPort);
        }
    }

    /** {@code sourcePort}: "0", "1"... or "error". */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Edge(String source, String sourcePort, String target) {}

    public record Position(double x, double y) {}

    public Node node(String id) {
        return nodes.stream().filter(n -> n.id().equals(id)).findFirst().orElse(null);
    }
}
