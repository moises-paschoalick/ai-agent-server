package ai.agent.persistence;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditLogContract;
import ai.agent.support.PostgresTestDatabase;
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
        PostgresDatabase broken = new PostgresDatabase(ai.agent.persistence.DatabaseUrl.parse(PostgresTestDatabase.url()));
        PostgresAuditLog failing = new PostgresAuditLog(broken);
        broken.close();

        failing.record(AuditEvent.of(AuditEvent.LLM_CALL));

        assertThat(failing.flush(Duration.ofSeconds(15))).isTrue();
        failing.close();
    }
}
