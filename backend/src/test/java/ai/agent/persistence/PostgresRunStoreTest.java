package ai.agent.persistence;

import ai.agent.memory.ConversationStore;
import ai.agent.runs.RunStore;
import ai.agent.runs.RunStoreContract;
import ai.agent.support.PostgresTestDatabase;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;

@Testcontainers(disabledWithoutDocker = true)
class PostgresRunStoreTest extends RunStoreContract {

    @Override
    protected RunStore fresh() {
        return new PostgresRunStore(PostgresTestDatabase.fresh(), Clock.systemUTC());
    }

    @Override
    protected RunStore reopen() {
        return new PostgresRunStore(PostgresTestDatabase.shared(), Clock.systemUTC());
    }

    @Override
    protected ConversationStore conversations() {
        return new PostgresConversationStore(PostgresTestDatabase.shared(), Clock.systemUTC());
    }
}
