package com.agentcore.persistence;

import com.agentcore.assistants.AssistantRepository;
import com.agentcore.assistants.AssistantRepositoryContract;
import com.agentcore.support.PostgresTestDatabase;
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
