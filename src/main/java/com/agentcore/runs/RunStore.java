package com.agentcore.runs;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs in memory (lost on restart), indexed by thread in creation order, plus the cancellation
 * flag of each run, read by the worker without the lock.
 */
@Component
public class RunStore {

    private final Map<String, Run> runs = new ConcurrentHashMap<>();
    private final Map<String, List<String>> byThread = new ConcurrentHashMap<>();
    private final Map<String, AtomicBoolean> cancelFlags = new ConcurrentHashMap<>();

    public void save(Run run) {
        if (runs.put(run.id(), run) == null) {
            List<String> ids = byThread.computeIfAbsent(run.threadId(), t -> new ArrayList<>());
            synchronized (ids) {
                ids.add(run.id());
            }
            cancelFlags.put(run.id(), new AtomicBoolean());
        }
    }

    public Optional<Run> find(String runId) {
        return Optional.ofNullable(runs.get(runId));
    }

    /** Oldest first. */
    public List<Run> forThread(String threadId) {
        List<String> ids = byThread.getOrDefault(threadId, List.of());
        synchronized (ids) {
            return ids.stream().map(runs::get).toList();
        }
    }

    public Optional<Run> active(String threadId) {
        return forThread(threadId).stream().filter(r -> r.status().isActive()).findFirst();
    }

    public List<Run> all() {
        return List.copyOf(runs.values());
    }

    public AtomicBoolean cancelFlag(String runId) {
        return cancelFlags.computeIfAbsent(runId, id -> new AtomicBoolean());
    }
}
