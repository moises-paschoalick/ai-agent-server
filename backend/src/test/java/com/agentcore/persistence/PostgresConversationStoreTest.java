package com.agentcore.persistence;

import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.ConversationStoreContract;
import com.agentcore.support.PostgresTestDatabase;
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
