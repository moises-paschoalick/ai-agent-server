package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;

/**
 * One kind of node. {@code run} receives its own copy of {@code msg}; a failure is thrown ({@link NodeFailure} or any
 * runtime exception) and goes to the error port, when the node has it, or ends the execution.
 */
public interface FlowNodeType {

    String type();

    /** Configuration problems, without the node id (the validation adds it); empty when valid. */
    List<String> validate(JsonNode config);

    /** Number of outputs (ports 0..n-1), not counting the error port. */
    default int outputs(JsonNode config) {
        return 1;
    }

    default boolean supportsErrorPort() {
        return true;
    }

    NodeResult run(ObjectNode msg, JsonNode config, NodeContext ctx);
}
