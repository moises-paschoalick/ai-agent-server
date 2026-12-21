package ai.agent.persistence;

import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class PostgresProviderKeyStoreTest {

    @Test
    void savesReplacesAndDeletes() {
        PostgresProviderKeyStore store = new PostgresProviderKeyStore(PostgresTestDatabase.fresh());
        assertThat(store.all()).isEmpty();

        store.save("openai", "ENC1", 1);
        store.save("anthropic", "ENC2", 2);
        store.save("openai", "ENC3", 3);
        assertThat(store.all()).containsExactlyInAnyOrderEntriesOf(java.util.Map.of("openai", "ENC3", "anthropic", "ENC2"));

        assertThat(store.delete("openai")).isTrue();
        assertThat(store.delete("openai")).isFalse();
        assertThat(store.all()).containsOnlyKeys("anthropic");
    }
}
