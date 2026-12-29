package ai.agent.audit;

import java.time.Instant;

/** Model and embedding calls of GET /usage/costs: from {@code since} (inclusive) to {@code until} (exclusive); null means "any". */
public record CostQuery(Instant since, Instant until, String threadId) {

    /** A call that got an answer (its tokens may have a cost); failed and cancelled calls have no tokens. */
    static boolean counts(AuditEvent event) {
        return AuditEvent.LLM_CALL.equals(event.type())
                && ("message".equals(event.outcome()) || "tool_call".equals(event.outcome()))
                || AuditEvent.EMBEDDING_CALL.equals(event.type()) && "success".equals(event.outcome());
    }

    boolean matches(AuditEvent event) {
        return counts(event)
                && (threadId == null || threadId.equals(event.threadId()))
                && (since == null || !event.at().isBefore(since))
                && (until == null || event.at().isBefore(until));
    }
}
