package ai.agent.persistence;

import ai.agent.memory.ConversationStore;
import ai.agent.memory.ConversationStoreContract;
import ai.agent.support.PostgresTestDatabase;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;

@Testcontainers(disabledWithoutDocker = true)
class PostgresConversationStoreTest extends ConversationStoreContract {

    @Override
    protected ConversationStore fresh() {
        return new PostgresConversationStore(PostgresTestDatabase.fresh(), Clock.systemUTC());
    }

    @Override
    protected ConversationStore reopen() {
        return new PostgresConversationStore(PostgresTestDatabase.shared(), Clock.systemUTC());
    }
}
