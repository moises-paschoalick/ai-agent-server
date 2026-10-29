package ai.agent.persistence;

import ai.agent.assistants.AssistantRepository;
import ai.agent.assistants.AssistantRepositoryContract;
import ai.agent.support.PostgresTestDatabase;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;

@Testcontainers(disabledWithoutDocker = true)
class PostgresAssistantRepositoryTest extends AssistantRepositoryContract {

    @Override
    protected AssistantRepository fresh() {
        return new PostgresAssistantRepository(PostgresTestDatabase.fresh(), Clock.systemUTC());
    }

    @Override
    protected AssistantRepository reopen() {
        return new PostgresAssistantRepository(PostgresTestDatabase.shared(), Clock.systemUTC());
    }
}
