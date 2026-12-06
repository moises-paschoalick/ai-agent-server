package ai.agent.persistence;

import ai.agent.memory.ConversationStore;
import ai.agent.memory.ConversationStoreContract;
import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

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

    @Test
    void bodyWrittenBeforeImagesExistedIsReadWithoutImages() {
        PostgresDatabase db = PostgresTestDatabase.shared();
        String id = store.create();
        db.jdbc().sql("INSERT INTO messages (id, thread_id, role, created_at, body) VALUES (?, ?, 'USER', 1, CAST(? AS json))")
                .params("msg_old", id, "{\"id\":\"msg_old\",\"threadId\":\"" + id
                        + "\",\"role\":\"USER\",\"content\":\"oi\",\"createdAt\":1}")
                .update();

        assertThat(reopen().messages(id)).singleElement().satisfies(m -> {
            assertThat(m.content()).isEqualTo("oi");
            assertThat(m.images()).isEmpty();
        });
    }

    @Test
    void imageInlinedBeforeTheMediaStoreIsReadAsInline() {
        PostgresDatabase db = PostgresTestDatabase.shared();
        String id = store.create();
        db.jdbc().sql("INSERT INTO messages (id, thread_id, role, created_at, body) VALUES (?, ?, 'USER', 1, CAST(? AS json))")
                .params("msg_inline", id, "{\"id\":\"msg_inline\",\"threadId\":\"" + id
                        + "\",\"role\":\"USER\",\"content\":\"o que é?\",\"createdAt\":1,"
                        + "\"images\":[{\"mimeType\":\"image/png\",\"data\":\"iVBORw0KGgo=\"}]}")
                .update();

        assertThat(reopen().messages(id)).singleElement().satisfies(m -> {
            assertThat(m.images()).containsExactly(ai.agent.memory.MessageImage.inline("image/png", "iVBORw0KGgo="));
            assertThat(m.images().getFirst().inMediaStore()).isFalse();
        });
    }
}
