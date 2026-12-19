package ai.agent.flows;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.List;

/** JSON of /flows. The top-level trigger, nodes and edges are the draft. */
public final class FlowViews {

    private FlowViews() {
    }

    /** Body of POST and PUT /flows: the draft and its label. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Request(String name, FlowGraph.Trigger trigger, List<FlowGraph.Node> nodes, List<FlowGraph.Edge> edges) {

        FlowGraph graph() {
            return new FlowGraph(trigger, nodes, edges);
        }
    }

    /** {@code status}: draft (never published or unpublished) or published; {@code draftChanged}: differs from the published version. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record View(String id, String object, String name, String status, Integer publishedVersion, String toolName,
                       String declaredName, boolean draftChanged, FlowGraph.Trigger trigger, List<FlowGraph.Node> nodes, List<FlowGraph.Edge> edges,
                       List<VersionView> versions, JsonNode lastTestArguments, long createdAt, long updatedAt) {

        public static View of(Flow f) {
            FlowGraph draft = f.draft();
            boolean changed = f.published().map(v -> !v.graph().equals(draft)).orElse(false);
            return new View(f.id(), "flow", f.name(), f.publishedVersion() == null ? "draft" : "published", f.publishedVersion(),
                    f.publishedToolName(), f.toolName(), changed, draft.trigger(), draft.nodes(), draft.edges(),
                    f.versions().stream().map(v -> new VersionView(v.version(), v.publishedAt())).toList(),
                    f.lastTestArguments(), f.createdAt(), f.updatedAt());
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record VersionView(int version, long publishedAt) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record TestRequest(JsonNode arguments) {}

    /**
     * One execution. {@code flowVersion}: the number, or "draft" for a test. {@code result}: the text the model
     * receives. {@code steps} only in the detail.
     */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ExecutionView(String id, String object, String flowId, Object flowVersion, String threadId, String runId,
                                String toolCallId, String status, long startedAt, long durationMs, String result, String error,
                                List<FlowExecution.Step> steps) {

        public static ExecutionView of(FlowExecution e, boolean withSteps) {
            return new ExecutionView(e.id(), "flow_execution", e.flowId(), e.flowVersion() == null ? "draft" : e.flowVersion(),
                    e.threadId(), e.runId(), e.toolCallId(), e.status().json(), e.startedAt(), e.durationMs(), e.result(), e.error(),
                    withSteps ? e.steps() : null);
        }
    }
}
