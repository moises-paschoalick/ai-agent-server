package ai.agent.audit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryAuditLogTest extends AuditLogContract {

    @Override
    protected AuditLog fresh() {
        return new InMemoryAuditLog();
    }

    @Test
    void keepsOnlyTheLastEvents() {
        InMemoryAuditLog small = new InMemoryAuditLog(3);
        for (int i = 0; i < 5; i++) {
            small.record(AuditEvent.of("e" + i));
        }

        assertThat(small.query(new AuditQuery(null, null, null, null, null, 50)))
                .extracting(AuditEvent::type).containsExactly("e4", "e3", "e2");
    }

    @Test
    void hashTellsKeysApartWithoutRevealingThem() {
        String hash = AuditContext.hash("test-api-key-0123456789abcdef");

        assertThat(hash).hasSize(12).matches("[0-9a-f]{12}").isNotEqualTo(AuditContext.hash("other-key"));
        assertThat(hash).isEqualTo(AuditContext.hash("test-api-key-0123456789abcdef"));
    }
}
