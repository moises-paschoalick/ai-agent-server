package ai.agent.persistence;

import ai.agent.support.PostgresTestDatabase;
import ai.agent.tools.ToolRepository;
import ai.agent.tools.ToolRepositoryContract;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;

@Testcontainers(disabledWithoutDocker = true)
class PostgresToolRepositoryTest extends ToolRepositoryContract {

    @Override
    protected ToolRepository fresh() {
        return new PostgresToolRepository(PostgresTestDatabase.fresh(), Clock.systemUTC());
    }

    @Override
    protected ToolRepository reopen() {
        return new PostgresToolRepository(PostgresTestDatabase.shared(), Clock.systemUTC());
    }
}
