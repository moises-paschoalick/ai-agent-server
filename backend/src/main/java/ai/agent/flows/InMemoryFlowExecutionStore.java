package ai.agent.flows;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** The last {@code capacity} executions, in memory: they are lost on restart, like the threads. */
public class InMemoryFlowExecutionStore implements FlowExecutionStore {

    private final Deque<FlowExecution> executions = new ArrayDeque<>();
    private final int capacity;

    public InMemoryFlowExecutionStore(int capacity) {
        this.capacity = capacity;
    }

    @Override
    public synchronized void save(FlowExecution execution) {
        executions.addFirst(execution);
        while (executions.size() > capacity) {
            executions.removeLast();
        }
    }

    @Override
    public synchronized Optional<FlowExecution> find(String flowId, String id) {
        return executions.stream().filter(e -> e.flowId().equals(flowId) && e.id().equals(id)).findFirst();
    }

    @Override
    public synchronized List<FlowExecution> list(String flowId, boolean onlyErrors, int limit) {
        return executions.stream()
                .filter(e -> e.flowId().equals(flowId))
                .filter(e -> !onlyErrors || e.status() != FlowExecution.Status.SUCCESS)
                .limit(limit)
                .toList();
    }

    @Override
    public synchronized Optional<FlowExecution> findByToolCall(String runId, String toolCallId) {
        if (runId == null || toolCallId == null) {
            return Optional.empty();
        }
        return executions.stream()
                .filter(e -> runId.equals(e.runId()) && toolCallId.equals(e.toolCallId()))
                .findFirst();
    }

    @Override
    public synchronized void deleteThread(String threadId) {
        executions.removeIf(e -> Objects.equals(e.threadId(), threadId));
    }

    @Override
    public synchronized void deleteFlow(String flowId) {
        executions.removeIf(e -> e.flowId().equals(flowId));
    }

    @Override
    public synchronized int deleteStartedBefore(long epochSecond) {
        int before = executions.size();
        executions.removeIf(e -> e.startedAt() < epochSecond);
        return before - executions.size();
    }
}
