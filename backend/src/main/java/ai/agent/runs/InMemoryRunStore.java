package ai.agent.runs;

import ai.agent.llm.CancelSignal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs in memory (lost on restart).
 */
public class InMemoryRunStore implements RunStore {

    private final Map<String, Run> runs = new ConcurrentHashMap<>();
    private final Map<String, List<String>> byThread = new ConcurrentHashMap<>();
    private final Map<String, CancelSignal> cancelSignals = new ConcurrentHashMap<>();
    /** Ids in creation order. */
    private final List<String> order = new ArrayList<>();

    @Override
    public void save(Run run) {
        if (runs.put(run.id(), run) == null) {
            List<String> ids = byThread.computeIfAbsent(run.threadId(), t -> new ArrayList<>());
            synchronized (ids) {
                ids.add(run.id());
            }
            synchronized (order) {
                order.add(run.id());
            }
        }
        if (run.status().isTerminal()) {
            cancelSignals.remove(run.id());
        }
    }

    @Override
    public Optional<Run> find(String runId) {
        return Optional.ofNullable(runs.get(runId));
    }

    @Override
    public List<Run> forThread(String threadId) {
        List<String> ids = byThread.getOrDefault(threadId, List.of());
        synchronized (ids) {
            return ids.stream().map(runs::get).toList();
        }
    }

    @Override
    public List<Run> all() {
        return List.copyOf(runs.values());
    }

    @Override
    public List<Run> bySource(String source, String assistantId, boolean withoutAssistant, String beforeRunId, int limit) {
        List<Run> oldestFirst;
        synchronized (order) {
            oldestFirst = order.stream().map(runs::get).toList();
        }
        return RunStore.newestFirst(oldestFirst, source, assistantId, withoutAssistant, beforeRunId, limit);
    }

    @Override
    public CancelSignal cancelSignal(String runId) {
        return cancelSignals.computeIfAbsent(runId, id -> new CancelSignal());
    }
}
