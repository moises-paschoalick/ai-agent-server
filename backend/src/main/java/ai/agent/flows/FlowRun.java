package ai.agent.flows;

import java.util.List;

/** The outcome of one execution: {@code result} is the text the model receives as the tool result. */
public record FlowRun(FlowExecution.Status status, String result, String error, List<FlowExecution.Step> steps,
                      long startedAt, long durationMs) {

    public FlowRun {
        steps = List.copyOf(steps);
    }
}
