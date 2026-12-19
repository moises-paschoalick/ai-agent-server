package ai.agent.runs;

import ai.agent.engine.RunOutcome;
import ai.agent.memory.ToolCall;

import java.util.List;

/** The state a run moves to when an execution ends: shared by the /v1 worker and the playground chat. */
public final class RunOutcomes {

    private RunOutcomes() {
    }

    /**
     * The next snapshot of {@code current} (in progress) for {@code outcome}, with its usage added. {@code cancelled}
     * wins over the outcome; the caller closes the pending tool calls then. {@code expiresAt} is set on requires_action,
     * null for a run that does not expire.
     */
    public static Run next(Run current, RunOutcome outcome, boolean cancelled, long now, Long expiresAt, List<ToolCall> pending) {
        Run run = current.withUsage(current.usage().plus(outcome.usage()));
        if (cancelled || outcome instanceof RunOutcome.CancelledOutcome) {
            return run.withStatus(RunStatus.CANCELLED).withCancelledAt(now).withRequiredToolCalls(List.of());
        }
        return switch (outcome) {
            case RunOutcome.MessageOutcome m -> run.withStatus(RunStatus.COMPLETED).withCompletedAt(now);
            case RunOutcome.ToolCallsOutcome t -> run.withStatus(RunStatus.REQUIRES_ACTION)
                    .withRequiredToolCalls(pending).withExpiresAt(expiresAt);
            case RunOutcome.IncompleteOutcome i -> run.withStatus(RunStatus.INCOMPLETE)
                    .withIncompleteReason(i.reason()).withCompletedAt(now);
            case RunOutcome.FailedOutcome f -> run.withStatus(RunStatus.FAILED).withFailedAt(now)
                    .withLastError(new Run.LastError(f.code(), f.message()));
            case RunOutcome.CancelledOutcome c -> run.withStatus(RunStatus.CANCELLED).withCancelledAt(now);
        };
    }
}
