package ai.agent.persistence;

import ai.agent.media.MediaItem;
import ai.agent.media.MediaKind;
import ai.agent.media.MediaStore;
import ai.agent.media.MediaStoreContract;
import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class PostgresMediaStoreTest extends MediaStoreContract {

    private PostgresConversationStore threads;

    @Override
    protected MediaStore fresh() {
        PostgresDatabase db = PostgresTestDatabase.fresh();
        threads = new PostgresConversationStore(db, Clock.systemUTC());
        return new PostgresMediaStore(db, Clock.systemUTC());
    }

    @Override
    protected String thread() {
        return threads.create();
    }

    @Test
    void removingTheThreadRowRemovesItsMedia() {
        String thread = thread();
        MediaItem item = store.save(thread, MediaKind.IMAGE, "image/png", new byte[] {1, 2, 3});

        threads.delete(thread);

        assertThat(store.find(item.id())).isEmpty();
    }

    @Test
    void mediaSurvivesAReopenedStore() {
        String thread = thread();
        MediaItem item = store.save(thread, MediaKind.IMAGE, "image/webp", new byte[] {9, 8, 7});

        MediaStore reopened = new PostgresMediaStore(PostgresTestDatabase.shared(), Clock.systemUTC());

        assertThat(reopened.find(item.id())).hasValueSatisfying(c -> assertThat(c.bytes()).containsExactly(9, 8, 7));
    }
}
