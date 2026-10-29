package com.agentcore.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** What every {@link AuditLog} does, whatever the storage. */
public abstract class AuditLogContract {

    protected AuditLog audit;

    /** An empty log. */
    protected abstract AuditLog fresh();

    @BeforeEach
    void open() {
        audit = fresh();
    }

    private static final Instant T0 = Instant.parse("2026-11-01T12:00:00Z");

    private static AuditEvent call(String thread, String run, int secondsAfter) {
        return AuditEvent.of(AuditEvent.LLM_CALL).withAt(T0.plusSeconds(secondsAfter)).withScope(thread, run, "asst_1")
                .withCall("stub:stub-model", 120L, 10, 5, 15).withOutcome("message", null);
    }

    private static AuditQuery all() {
        return new AuditQuery(null, null, null, null, null, AuditQuery.MAX_LIMIT);
    }

    @Test
    void everyFieldRoundTripsNewestFirst() {
        AuditEvent first = call("thread_a", null, 0);
        AuditEvent second = AuditEvent.of(AuditEvent.TOOL_CALL).withAt(T0.plusSeconds(1)).withScope("thread_a", "run_1", "asst_1")
                .withTool("calculate", 3L).withOutcome("system", null).withDetail(Map.of("k", "v"));
        audit.record(first);
        audit.record(second);

        List<AuditEvent> events = audit.query(all());
        assertThat(events).hasSize(2);
        assertThat(events.get(0)).usingRecursiveComparison().ignoringFields("id").isEqualTo(second);
        assertThat(events.get(1)).usingRecursiveComparison().ignoringFields("id").isEqualTo(first);
        assertThat(events.get(0).id()).isGreaterThan(events.get(1).id());
    }

    @Test
    void filtersCombineAndLimitCuts() {
        audit.record(call("thread_a", null, 0));
        audit.record(call("thread_a", "run_1", 1));
        audit.record(call("thread_b", null, 2));
        audit.record(AuditEvent.of(AuditEvent.THREAD_DELETED).withAt(T0.plusSeconds(3)).withScope("thread_a", null, null));

        assertThat(audit.query(new AuditQuery("thread_a", null, null, null, null, 50))).hasSize(3);
        assertThat(audit.query(new AuditQuery("thread_a", null, null, AuditEvent.LLM_CALL, null, 50))).hasSize(2);
        assertThat(audit.query(new AuditQuery(null, "run_1", null, null, null, 50))).hasSize(1);
        assertThat(audit.query(new AuditQuery(null, null, "asst_1", null, null, 50))).hasSize(3);
        assertThat(audit.query(new AuditQuery(null, null, null, null, T0.plusSeconds(2), 50)))
                .extracting(AuditEvent::type).containsExactly(AuditEvent.THREAD_DELETED, AuditEvent.LLM_CALL);
        assertThat(audit.query(new AuditQuery(null, null, null, null, null, 1)))
                .extracting(AuditEvent::type).containsExactly(AuditEvent.THREAD_DELETED);
    }

    @Test
    void deleteOlderThanRemovesOnlyOldEvents() {
        audit.record(call("thread_a", null, 0));
        audit.record(call("thread_a", null, 100));

        assertThat(audit.deleteOlderThan(T0.plusSeconds(50))).isEqualTo(1);
        assertThat(audit.query(all())).extracting(AuditEvent::at).containsExactly(T0.plusSeconds(100));
    }
}
