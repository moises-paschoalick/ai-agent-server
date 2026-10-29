package com.agentcore.persistence;

import com.agentcore.audit.AuditEvent;
import com.agentcore.audit.AuditLog;
import com.agentcore.audit.AuditLogContract;
import com.agentcore.support.PostgresTestDatabase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class PostgresAuditLogTest extends AuditLogContract {

    private PostgresAuditLog log;

    @Override
    protected AuditLog fresh() {
        log = new PostgresAuditLog(PostgresTestDatabase.fresh());
        return log;
    }

    @AfterEach
    void close() {
        log.close();
    }

    @Test
    void aFailedWriteIsDroppedWithoutReachingTheCaller() {
        PostgresDatabase broken = new PostgresDatabase(com.agentcore.persistence.DatabaseUrl.parse(PostgresTestDatabase.url()));
        PostgresAuditLog failing = new PostgresAuditLog(broken);
        broken.close();

        failing.record(AuditEvent.of(AuditEvent.LLM_CALL));

        assertThat(failing.flush(Duration.ofSeconds(15))).isTrue();
        failing.close();
    }
}
