package ai.agent.runs;

import ai.agent.llm.CancelSignal;

import java.util.List;
import java.util.Optional;

/**
 * Runs indexed by thread in creation order, in memory or in PostgreSQL ({@code agent.store.type}),
 * plus the cancellation flag of each run, always local and read by the worker without the lock.
 */
public interface RunStore {

    /** Inserts or replaces the run (every transition stores a new snapshot). */
    void save(Run run);

    Optional<Run> find(String runId);

    /** Oldest first. */
    List<Run> forThread(String threadId);

    default Optional<Run> active(String threadId) {
        return forThread(threadId).stream().filter(r -> r.status().isActive()).findFirst();
    }

    List<Run> all();

    /** Runs in any of these statuses, in no particular order. */
    default List<Run> withStatus(RunStatus... statuses) {
        List<RunStatus> wanted = List.of(statuses);
        return all().stream().filter(r -> wanted.contains(r.status())).toList();
    }

    /**
     * Runs whose {@code metadata.source} is {@code source}, newest first, at most {@code limit}: of one assistant, of
     * none ({@code withoutAssistant}) or of any (both unset), older than the run {@code beforeRunId} when given.
     */
    default List<Run> bySource(String source, String assistantId, boolean withoutAssistant, String beforeRunId, int limit) {
        return newestFirst(all().stream().sorted(java.util.Comparator.comparingLong(Run::createdAt)).toList(),
                source, assistantId, withoutAssistant, beforeRunId, limit);
    }

    /** {@code oldestFirst} filtered as {@link #bySource} says. */
    static List<Run> newestFirst(List<Run> oldestFirst, String source, String assistantId, boolean withoutAssistant,
                                 String beforeRunId, int limit) {
        List<Run> result = new java.util.ArrayList<>();
        boolean started = beforeRunId == null;
        for (int i = oldestFirst.size() - 1; i >= 0 && result.size() < limit; i--) {
            Run run = oldestFirst.get(i);
            if (!started) {
                started = run.id().equals(beforeRunId);
                continue;
            }
            if (!source.equals(run.metadata().get("source"))) {
                continue;
            }
            if (withoutAssistant ? run.assistantId() != null : assistantId != null && !assistantId.equals(run.assistantId())) {
                continue;
            }
            result.add(run);
        }
        return result;
    }

    /** The signal that stops this run, the same for whoever asks until the run ends. */
    CancelSignal cancelSignal(String runId);
}
