package ai.agent.persistence;

import ai.agent.channels.ChannelStore;
import ai.agent.channels.ChannelStoreContract;
import ai.agent.media.MediaStore;
import ai.agent.memory.ConversationStore;
import ai.agent.support.PostgresTestDatabase;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;

@Testcontainers(disabledWithoutDocker = true)
class PostgresChannelStoreTest extends ChannelStoreContract {

    @Override
    protected ChannelStore fresh() {
        return new PostgresChannelStore(PostgresTestDatabase.fresh());
    }

    @Override
    protected ConversationStore conversations() {
        return new PostgresConversationStore(PostgresTestDatabase.shared(), Clock.systemUTC());
    }

    @Override
    protected MediaStore media() {
        return new PostgresMediaStore(PostgresTestDatabase.shared(), Clock.systemUTC());
    }
}
