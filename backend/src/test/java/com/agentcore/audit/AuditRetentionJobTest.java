package com.agentcore.audit;

import com.agentcore.support.MutableClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditRetentionJobTest {

    @Test
    void purgeDeletesEventsOlderThanTheRetention() {
        MutableClock clock = new MutableClock();
        InMemoryAuditLog audit = new InMemoryAuditLog();
        audit.record(AuditEvent.of("old").withAt(clock.instant()));
        clock.advance(Duration.ofDays(2));
        audit.record(AuditEvent.of("recent").withAt(clock.instant()));
        clock.advance(Duration.ofHours(1));

        assertThat(new AuditRetentionJob(audit, clock, Duration.ofDays(1)).purge()).isEqualTo(1);

        assertThat(audit.query(new AuditQuery(null, null, null, null, null, 50))).extracting(AuditEvent::type).containsExactly("recent");
    }

    @Test
    void retentionMustBePositive() {
        assertThatThrownBy(() -> new AuditRetentionJob(new InMemoryAuditLog(), new MutableClock(), Duration.ZERO))
                .hasMessageContaining("AGENT_AUDIT_RETENTION");
    }
}
