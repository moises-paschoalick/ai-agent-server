package com.agentcore.persistence;

import com.agentcore.memory.ConversationStore;
import com.agentcore.runs.RunStore;
import com.agentcore.runs.RunStoreContract;
import com.agentcore.support.PostgresTestDatabase;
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
