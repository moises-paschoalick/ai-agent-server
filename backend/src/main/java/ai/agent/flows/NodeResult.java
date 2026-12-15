package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;

/** What a node did: messages sent to some of its ports, or the tool result ({@code finish}). */
public record NodeResult(List<Output> outputs, JsonNode result) {

    public record Output(int port, ObjectNode msg) {}

    public static NodeResult to(int port, ObjectNode msg) {
        return new NodeResult(List.of(new Output(port, msg)), null);
    }

    public static NodeResult to(List<Output> outputs) {
        return new NodeResult(List.copyOf(outputs), null);
    }

    /** The path ends here, without error. */
    public static NodeResult none() {
        return new NodeResult(List.of(), null);
    }

    public static NodeResult finish(JsonNode result) {
        return new NodeResult(List.of(), result);
    }

    public boolean finished() {
        return result != null;
    }
}
