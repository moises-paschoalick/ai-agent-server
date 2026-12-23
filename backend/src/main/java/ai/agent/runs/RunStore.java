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
     * Which runs {@link #byOrigin} returns: those of {@code origin}, of one assistant, of none ({@code withoutAssistant})
     * or of any (both unset), of one key ({@code caller}, its hash) or of any, older than {@code beforeRunId} when given,
     * at most {@code limit}. The playground origin also takes the runs stored before the origin existed whose
     * {@code metadata.source} is playground.
     */
    record OriginQuery(String origin, String assistantId, boolean withoutAssistant, String caller, String beforeRunId, int limit) {

        public boolean matches(Run run) {
            boolean ofOrigin = run.origin() != null
                    ? run.origin().equals(origin)
                    : Run.ORIGIN_PLAYGROUND.equals(origin) && PlaygroundRuns.SOURCE.equals(run.metadata().get(PlaygroundRuns.SOURCE_KEY));
            if (!ofOrigin) {
                return false;
            }
            if (withoutAssistant ? run.assistantId() != null : assistantId != null && !assistantId.equals(run.assistantId())) {
                return false;
            }
            return caller == null || caller.equals(run.caller());
        }
    }

    /** The runs the query asks for, newest first. */
    default List<Run> byOrigin(OriginQuery query) {
        return newestFirst(all().stream().sorted(java.util.Comparator.comparingLong(Run::createdAt)).toList(), query);
    }

    /** {@code oldestFirst} filtered as the query says, newest first. */
    static List<Run> newestFirst(List<Run> oldestFirst, OriginQuery query) {
        List<Run> result = new java.util.ArrayList<>();
        boolean started = query.beforeRunId() == null;
        for (int i = oldestFirst.size() - 1; i >= 0 && result.size() < query.limit(); i--) {
            Run run = oldestFirst.get(i);
            if (!started) {
                started = run.id().equals(query.beforeRunId());
                continue;
            }
            if (query.matches(run)) {
                result.add(run);
            }
        }
        return result;
    }

    /** The signal that stops this run, the same for whoever asks until the run ends. */
    CancelSignal cancelSignal(String runId);
}
