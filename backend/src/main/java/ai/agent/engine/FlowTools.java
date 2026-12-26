package ai.agent.engine;

import ai.agent.tools.ToolDefinition;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Tools answered by published flows, run on the server. The published version is read at each call, so a publication
 * in the middle of a run applies from the next call on.
 */
public interface FlowTools {

    /** Where a flow tool runs: the thread, the run and the tool call, and the run's cancellation. */
    record Call(String threadId, String runId, String toolCallId, BooleanSupplier cancelled) {}

    /** The tools of the published flows the selection allows, with the trigger's description and parameters. */
    List<ToolDefinition> definitions(FlowToolSelection selection);

    /** A published flow has this tool name (false when flows are off). */
    boolean isFlow(String name);

    /** A flow exists with this tool name but is not published: the function stays out of the run (false when flows are off). */
    default boolean isDraftFlow(String name) {
        return false;
    }

    /** Runs the flow (or returns the result of the execution already made for this tool call): the tool result. */
    String execute(String name, String argumentsJson, Call call);

    static FlowTools none() {
        return new FlowTools() {
            @Override
            public List<ToolDefinition> definitions(FlowToolSelection selection) {
                return List.of();
            }

            @Override
            public boolean isFlow(String name) {
                return false;
            }

            @Override
            public String execute(String name, String argumentsJson, Call call) {
                throw new IllegalStateException("Flows are off");
            }
        };
    }
}
