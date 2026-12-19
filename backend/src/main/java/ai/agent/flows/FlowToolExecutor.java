package ai.agent.flows;

import ai.agent.engine.FlowToolSelection;
import ai.agent.engine.FlowTools;
import ai.agent.tools.FlowCatalog;
import ai.agent.tools.ToolDefinition;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;

import java.util.List;
import java.util.Optional;

/**
 * The flows as tools of the agent engine: the published triggers become tool definitions, and a call runs the
 * published version of that moment. A tool call that already has an execution gets the same result, without
 * running again. With AGENT_FLOWS_ENABLED=false there are no flow tools.
 */
public class FlowToolExecutor implements FlowTools, FlowCatalog {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final FlowSettings settings;
    private final FlowService flows;
    private final FlowExecutor executor;
    private final FlowExecutionStore executions;

    public FlowToolExecutor(FlowSettings settings, FlowService flows, FlowExecutor executor, FlowExecutionStore executions) {
        this.settings = settings;
        this.flows = flows;
        this.executor = executor;
        this.executions = executions;
    }

    @Override
    public List<ToolDefinition> definitions(FlowToolSelection selection) {
        if (!settings.enabled()) {
            return List.of();
        }
        return flows.published().stream()
                .filter(f -> selection.allows(f.publishedToolName()))
                .map(f -> definition(f.published().orElseThrow().graph().trigger()))
                .toList();
    }

    @Override
    public List<PublishedFlow> published() {
        if (!settings.enabled()) {
            return List.of();
        }
        return flows.published().stream().map(f -> {
            FlowVersion v = f.published().orElseThrow();
            return new PublishedFlow(f.id(), v.version(), definition(v.graph().trigger()));
        }).toList();
    }

    static ToolDefinition definition(FlowGraph.Trigger trigger) {
        return new ToolDefinition(trigger.name(), trigger.description() == null ? "" : trigger.description(),
                trigger.parameters() == null ? ToolDefinition.emptyParameters() : trigger.parameters(), false);
    }

    @Override
    public boolean isFlow(String name) {
        return settings.enabled() && name != null && flows.published(name).isPresent();
    }

    @Override
    public boolean isDraftFlow(String name) {
        return settings.enabled() && name != null && !isFlow(name) && flows.declaredBy(name).isPresent();
    }

    @Override
    public Optional<ToolDefinition> definitionOf(String name) {
        if (!settings.enabled()) {
            return Optional.empty();
        }
        return flows.declaredBy(name).map(Flow::toolTrigger).map(FlowToolExecutor::definition);
    }

    @Override
    public String execute(String name, String argumentsJson, Call call) {
        Optional<FlowExecution> done = executions.findByToolCall(call.runId(), call.toolCallId());
        if (done.isPresent()) {
            return done.get().result();
        }
        Optional<Flow> flow = settings.enabled() ? flows.published(name) : Optional.empty();
        if (flow.isEmpty()) {
            return error("The flow of tool '" + name + "' is no longer published.");
        }
        FlowVersion version = flow.get().published().orElseThrow();
        FlowRun run = executor.execute(version.graph(), arguments(argumentsJson), call.cancelled(), text -> text);
        flows.record(flow.get().id(), version.version(), call.threadId(), call.runId(), call.toolCallId(), run);
        return run.result();
    }

    /** The model's arguments; text that is not JSON goes as a string, which the argument check refuses. */
    private static JsonNode arguments(String json) {
        if (json == null || json.isBlank()) {
            return JsonNodeFactory.instance.objectNode();
        }
        try {
            return JSON.readTree(json);
        } catch (RuntimeException e) {
            return JsonNodeFactory.instance.stringNode(json);
        }
    }

    private static String error(String message) {
        return JSON.writeValueAsString(JsonNodeFactory.instance.objectNode().put("error", message));
    }
}
