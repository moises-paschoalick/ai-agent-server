package ai.agent.flows;

import java.util.List;
import java.util.Optional;

/** The record of each flow execution: newest first in {@link #list}. */
public interface FlowExecutionStore {

    void save(FlowExecution execution);

    Optional<FlowExecution> find(String flowId, String id);

    /** At most {@code limit}, newest first; {@code onlyErrors}: status error or limit. */
    List<FlowExecution> list(String flowId, boolean onlyErrors, int limit);

    /** The execution already made for this tool call of this run, if any. */
    Optional<FlowExecution> findByToolCall(String runId, String toolCallId);

    void deleteThread(String threadId);

    void deleteFlow(String flowId);

    /** Deletes the executions started before {@code epochSecond}; returns how many. */
    int deleteStartedBefore(long epochSecond);
}
