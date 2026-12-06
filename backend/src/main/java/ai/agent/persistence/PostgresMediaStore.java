package ai.agent.persistence;

import ai.agent.common.Ids;
import ai.agent.media.MediaContent;
import ai.agent.media.MediaItem;
import ai.agent.media.MediaKind;
import ai.agent.media.MediaStore;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Clock;
import java.util.Optional;

/** Media in the {@code media} table; rows go away with their thread (ON DELETE CASCADE). */
public class PostgresMediaStore implements MediaStore {

    private final JdbcClient jdbc;
    private final Clock clock;

    public PostgresMediaStore(PostgresDatabase database, Clock clock) {
        this.jdbc = database.jdbc();
        this.clock = clock;
    }

    @Override
    public MediaItem save(String threadId, MediaKind kind, String mimeType, byte[] bytes) {
        MediaItem item = new MediaItem(Ids.newId("med_"), threadId, kind, mimeType, bytes.length,
                clock.instant().getEpochSecond());
        jdbc.sql("INSERT INTO media (id, thread_id, kind, mime_type, size, bytes, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)")
                .params(item.id(), threadId, kind.value(), mimeType, item.size(), bytes, item.createdAt())
                .update();
        return item;
    }

    @Override
    public Optional<MediaContent> find(String id) {
        return jdbc.sql("SELECT thread_id, kind, mime_type, size, created_at, bytes FROM media WHERE id = ?").param(id)
                .query((rs, n) -> new MediaContent(
                        new MediaItem(id, rs.getString(1), MediaKind.of(rs.getString(2)), rs.getString(3), rs.getInt(4),
                                rs.getLong(5)),
                        rs.getBytes(6)))
                .optional();
    }

    @Override
    public void delete(String id) {
        jdbc.sql("DELETE FROM media WHERE id = ?").param(id).update();
    }

    @Override
    public void deleteThread(String threadId) {
        jdbc.sql("DELETE FROM media WHERE thread_id = ?").param(threadId).update();
    }
}
