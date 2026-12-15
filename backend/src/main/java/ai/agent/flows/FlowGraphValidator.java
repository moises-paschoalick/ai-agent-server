package ai.agent.flows;

import ai.agent.errors.ValidationException;
import ai.agent.tools.SchemaValidator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Checks a graph before it is saved (types, ids, edges, ports, node configuration, expressions and the trigger's
 * schema by the catalog rules) and before it is published (a Tool output reachable from the trigger).
 */
public class FlowGraphValidator {

    public static final String TOOL_OUTPUT = "tool-output";
    private static final Pattern NODE_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private final FlowNodeRegistry registry;
    private final Expressions expressions;

    public FlowGraphValidator(FlowNodeRegistry registry, Expressions expressions) {
        this.registry = registry;
        this.expressions = expressions;
    }

    /** Throws {@link ValidationException} (400 invalid_request) with every problem found. */
    public void validate(FlowGraph graph) {
        if (graph == null) {
            throw new ValidationException("The flow needs a graph.");
        }
        FlowGraph.Trigger trigger = graph.trigger();
        if (trigger == null) {
            throw new ValidationException("The flow needs a trigger: the tool with name, description and parameters.");
        }
        // Same messages as POST /tools
        SchemaValidator.validateName(trigger.name());
        if (trigger.parameters() != null) {
            SchemaValidator.validateParameters(trigger.parameters());
        }

        List<String> problems = new ArrayList<>();
        Map<String, FlowGraph.Node> nodes = new HashMap<>();
        for (FlowGraph.Node node : graph.nodes()) {
            String id = node.id();
            if (id == null || !NODE_ID.matcher(id).matches()) {
                problems.add("Node id '" + id + "' must have 1 to 64 letters, digits, '_' or '-'");
                continue;
            }
            if (id.equals(FlowGraph.TRIGGER)) {
                problems.add("Node id 'trigger' is reserved for the trigger");
                continue;
            }
            if (nodes.put(id, node) != null) {
                problems.add("Node id '" + id + "' is repeated");
                continue;
            }
            var type = registry.find(node.type());
            if (type.isEmpty()) {
                problems.add("Node '" + id + "' has an unknown type '" + node.type() + "'");
                continue;
            }
            for (String problem : type.get().validate(node.config())) {
                problems.add("Node '" + id + "' (" + node.type() + "): " + problem);
            }
            for (String problem : expressions.problems(node.config())) {
                problems.add("Node '" + id + "' (" + node.type() + "): " + problem);
            }
            if (node.errorPort() && !type.get().supportsErrorPort()) {
                problems.add("Node '" + id + "' (" + node.type() + ") cannot have an error port");
            }
        }
        for (FlowGraph.Edge edge : graph.edges()) {
            String problem = edgeProblem(edge, nodes);
            if (problem != null) {
                problems.add("Edge " + describe(edge) + ": " + problem);
            }
        }
        if (!problems.isEmpty()) {
            throw new ValidationException(String.join("; ", problems));
        }
    }

    /** {@link #validate} plus a Tool output reachable from the trigger. */
    public void validateForPublish(FlowGraph graph) {
        validate(graph);
        if (!reachesToolOutput(graph)) {
            throw new ValidationException("The flow has no path from the trigger to a Tool output node, so it would never return a result.");
        }
    }

    static boolean reachesToolOutput(FlowGraph graph) {
        Set<String> seen = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>(List.of(FlowGraph.TRIGGER));
        while (!queue.isEmpty()) {
            String id = queue.poll();
            if (!seen.add(id)) {
                continue;
            }
            FlowGraph.Node node = graph.node(id);
            if (node != null && TOOL_OUTPUT.equals(node.type())) {
                return true;
            }
            graph.edges().stream().filter(e -> e.source().equals(id)).forEach(e -> queue.add(e.target()));
        }
        return false;
    }

    private String edgeProblem(FlowGraph.Edge edge, Map<String, FlowGraph.Node> nodes) {
        if (edge.source() == null || edge.target() == null) {
            return "needs a source and a target";
        }
        if (edge.target().equals(FlowGraph.TRIGGER)) {
            return "the trigger cannot receive edges";
        }
        if (!nodes.containsKey(edge.target())) {
            return "target node '" + edge.target() + "' does not exist";
        }
        String port = edge.sourcePort() == null ? "0" : edge.sourcePort();
        if (edge.source().equals(FlowGraph.TRIGGER)) {
            return port.equals("0") ? null : "the trigger has only the output 0";
        }
        FlowGraph.Node source = nodes.get(edge.source());
        if (source == null) {
            return "source node '" + edge.source() + "' does not exist";
        }
        FlowNodeType type = registry.find(source.type()).orElse(null);
        if (type == null) {
            return null; // already reported on the node
        }
        if (port.equals(FlowGraph.ERROR_PORT)) {
            return source.errorPort() ? null : "node '" + source.id() + "' (" + source.type() + ") has no error port";
        }
        int outputs;
        try {
            outputs = type.outputs(source.config());
        } catch (RuntimeException e) {
            return null; // the configuration problem is already reported on the node
        }
        if (!port.matches("\\d{1,4}") || Integer.parseInt(port) >= outputs) {
            return "node '" + source.id() + "' (" + source.type() + ") has no output " + port
                    + (outputs == 0 ? "" : " (outputs 0 to " + (outputs - 1) + ")");
        }
        return null;
    }

    private static String describe(FlowGraph.Edge edge) {
        return "'" + edge.source() + "':" + (edge.sourcePort() == null ? "0" : edge.sourcePort()) + " -> '" + edge.target() + "'";
    }
}
