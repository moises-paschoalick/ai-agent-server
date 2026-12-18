package ai.agent.flows;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.List;

/**
 * One run of a flow, with the path it took. {@code flowVersion} null: a test of the draft. {@code threadId},
 * {@code runId} and {@code toolCallId} are null in tests. Inputs, outputs, errors and the result are stored with
 * the connection secrets masked; each step input and output is cut at {@link #MAX_STEP_BYTES} for the record.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FlowExecution(String id, String flowId, Integer flowVersion, String threadId, String runId, String toolCallId,
                            Status status, long startedAt, long durationMs, String result, String error, List<Step> steps) {

    public static final int MAX_STEP_BYTES = 64 * 1024;

    public enum Status {
        SUCCESS, ERROR, LIMIT;

        public String json() {
            return name().toLowerCase();
        }
    }

    public FlowExecution {
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    /** {@code port}: the output taken ("0", "1"... or "error"), null when the node stopped the path or the flow. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Step(String nodeId, String nodeType, String port, JsonNode input, JsonNode output, long durationMs,
                       String error) {}
}
