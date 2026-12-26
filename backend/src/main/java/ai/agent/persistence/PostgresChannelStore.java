package ai.agent.persistence;

import ai.agent.channels.Channel;
import ai.agent.channels.ChannelContact;
import ai.agent.channels.ChannelMessage;
import ai.agent.channels.ChannelStore;
import ai.agent.common.Page;
import ai.agent.errors.ValidationException;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/** Channels in {@code channels}, {@code channel_contacts} and {@code channel_messages}; foreign keys do the removals. */
public class PostgresChannelStore implements ChannelStore {

    private final PostgresDatabase database;
    private final JdbcClient jdbc;

    public PostgresChannelStore(PostgresDatabase database) {
        this.database = database;
        this.jdbc = database.jdbc();
    }

    @Override
    public List<Channel> channels() {
        return jdbc.sql("SELECT body FROM channels ORDER BY seq")
                .query((rs, n) -> Json.read(rs.getString(1), Channel.class)).list();
    }

    @Override
    public Optional<Channel> channel(String id) {
        return jdbc.sql("SELECT body FROM channels WHERE id = ?").param(id)
                .query((rs, n) -> Json.read(rs.getString(1), Channel.class)).optional();
    }

    @Override
    public void saveChannel(Channel channel) {
        jdbc.sql("""
                INSERT INTO channels (id, bot_id, created_at, body) VALUES (?, ?, ?, ?::json)
                ON CONFLICT (id) DO UPDATE SET bot_id = EXCLUDED.bot_id, body = EXCLUDED.body
                """)
                .params(channel.id(), channel.isWebChannel() ? null : channel.botId(), channel.createdAt(), Json.write(channel)).update();
    }

    @Override
    public boolean deleteChannel(String id) {
        return database.inTransaction(() -> {
            // Waits for the updates under way, so no file is linked to a message after its files were deleted
            jdbc.sql("SELECT id FROM channel_messages WHERE channel_id = ? FOR UPDATE").param(id).query(String.class).list();
            jdbc.sql("DELETE FROM media WHERE id IN (SELECT body->>'mediaId' FROM channel_messages WHERE channel_id = ?)").param(id).update();
            return jdbc.sql("DELETE FROM channels WHERE id = ?").param(id).update() > 0;
        });
    }

    @Override
    public Optional<ChannelContact> contact(String channelId, String contactId) {
        return jdbc.sql("SELECT name, thread_id FROM channel_contacts WHERE channel_id = ? AND contact_id = ?")
                .params(channelId, contactId)
                .query((rs, n) -> new ChannelContact(channelId, contactId, rs.getString(1), rs.getString(2))).optional();
    }

    @Override
    public Page<ChannelContact> contacts(String channelId, int limit, String after) {
        // last: the position of the contact's latest message, 0 without messages
        String contacts = """
                WITH contacts AS (SELECT contact_id, name, thread_id, COALESCE((SELECT max(m.seq) FROM channel_messages m
                        WHERE m.channel_id = c.channel_id AND m.contact_id = c.contact_id), 0) AS last
                    FROM channel_contacts c WHERE channel_id = ?)
                """;
        long last = after == null ? Long.MAX_VALUE
                : jdbc.sql(contacts + "SELECT last FROM contacts WHERE contact_id = ?").params(channelId, after).query(Long.class).optional()
                        .orElseThrow(() -> new ValidationException("No item found with id '" + after + "'.", "after"));
        List<ChannelContact> found = jdbc.sql(contacts + """
                SELECT contact_id, name, thread_id FROM contacts WHERE last < ? OR (last = ? AND contact_id > ?)
                ORDER BY last DESC, contact_id LIMIT ?
                """).params(channelId, last, last, after == null ? "" : after, limit + 1)
                .query((rs, n) -> new ChannelContact(channelId, rs.getString(1), rs.getString(2), rs.getString(3))).list();
        return page(found, limit, ChannelContact::id);
    }

    @Override
    public List<ChannelContact> contactsWithThread() {
        return jdbc.sql("SELECT channel_id, contact_id, name, thread_id FROM channel_contacts WHERE thread_id IS NOT NULL")
                .query((rs, n) -> new ChannelContact(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4))).list();
    }

    @Override
    public Optional<String> linkThread(String channelId, String contactId, String threadId) {
        return jdbc.sql("""
                UPDATE channel_contacts SET thread_id = COALESCE(thread_id, ?) WHERE channel_id = ? AND contact_id = ?
                RETURNING thread_id
                """).params(threadId, channelId, contactId).query(String.class).optional();
    }

    @Override
    public boolean usedByOthers(String threadId, String contactId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM channel_messages WHERE thread_id = ? AND contact_id <> ?)")
                .params(threadId, contactId).query(Boolean.class).single();
    }

    @Override
    public void setContactThread(String channelId, String contactId, String threadId) {
        jdbc.sql("UPDATE channel_contacts SET thread_id = ? WHERE channel_id = ? AND contact_id = ?")
                .params(threadId, channelId, contactId).update();
    }

    @Override
    public void clearContactThreads(String channelId) {
        jdbc.sql("UPDATE channel_contacts SET thread_id = NULL WHERE channel_id = ?").param(channelId).update();
    }

    @Override
    public boolean receive(ChannelMessage m) {
        return database.inTransaction(() -> {
            // Locks the channel row: a channel deleted meanwhile is not a foreign key error
            if (jdbc.sql("SELECT id FROM channels WHERE id = ? FOR SHARE").param(m.channelId()).query(String.class).optional().isEmpty()) {
                return false;
            }
            boolean added = jdbc.sql("""
                    INSERT INTO channel_messages (id, channel_id, contact_id, bot_id, update_id, body) VALUES (?, ?, ?, ?, ?, ?::json)
                    ON CONFLICT (channel_id, bot_id, update_id) DO NOTHING
                    """)
                    .params(m.id(), m.channelId(), m.contactId(), m.botId(), m.updateId(), Json.write(m)).update() > 0;
            if (added) {
                jdbc.sql("""
                        INSERT INTO channel_contacts (channel_id, contact_id, name) VALUES (?, ?, ?)
                        ON CONFLICT (channel_id, contact_id) DO UPDATE SET name = EXCLUDED.name
                        """)
                        .params(m.channelId(), m.contactId(), m.contactName()).update();
            }
            return added;
        });
    }

    @Override
    public Optional<ChannelMessage> message(String id) {
        return jdbc.sql("SELECT body FROM channel_messages WHERE id = ?").param(id)
                .query((rs, n) -> Json.read(rs.getString(1), ChannelMessage.class)).optional();
    }

    @Override
    public Optional<ChannelMessage> update(String id, UnaryOperator<ChannelMessage> change) {
        return database.inTransaction(() -> {
            Optional<ChannelMessage> changed = jdbc.sql("SELECT body FROM channel_messages WHERE id = ? FOR UPDATE").param(id)
                    .query((rs, n) -> Json.read(rs.getString(1), ChannelMessage.class)).optional().map(change);
            changed.ifPresent(m -> jdbc.sql("UPDATE channel_messages SET thread_id = ?, finished_at = ?, body = ?::json WHERE id = ?")
                    .params(m.threadId(), m.finishedAt(), Json.write(m), id).update());
            return changed;
        });
    }

    @Override
    public Optional<ChannelMessage> nextPending(String channelId, String contactId) {
        return jdbc.sql("""
                SELECT body FROM channel_messages WHERE channel_id = ? AND contact_id = ? AND finished_at IS NULL
                ORDER BY seq LIMIT 1
                """).params(channelId, contactId)
                .query((rs, n) -> Json.read(rs.getString(1), ChannelMessage.class)).optional();
    }

    @Override
    public List<ChannelMessage> unfinished() {
        return jdbc.sql("SELECT body FROM channel_messages WHERE finished_at IS NULL ORDER BY seq")
                .query((rs, n) -> Json.read(rs.getString(1), ChannelMessage.class)).list();
    }

    @Override
    public boolean hasNewer(ChannelMessage m) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM channel_messages WHERE channel_id = ? AND contact_id = ?
                    AND seq > (SELECT seq FROM channel_messages WHERE id = ?))
                """).params(m.channelId(), m.contactId(), m.id()).query(Boolean.class).single();
    }

    @Override
    public Page<ChannelMessage> messages(String channelId, int limit, String after) {
        long before = after == null ? Long.MAX_VALUE
                : jdbc.sql("SELECT seq FROM channel_messages WHERE id = ? AND channel_id = ?").params(after, channelId)
                        .query(Long.class).optional()
                        .orElseThrow(() -> new ValidationException("No item found with id '" + after + "'.", "after"));
        List<ChannelMessage> found = jdbc.sql("SELECT body FROM channel_messages WHERE channel_id = ? AND seq < ? ORDER BY seq DESC LIMIT ?")
                .params(channelId, before, limit + 1)
                .query((rs, n) -> Json.read(rs.getString(1), ChannelMessage.class)).list();
        return page(found, limit, ChannelMessage::id);
    }

    /** {@code found} has one more item than the page when there is another page. */
    private static <T> Page<T> page(List<T> found, int limit, Function<T, String> id) {
        List<T> data = List.copyOf(found.subList(0, Math.min(limit, found.size())));
        return new Page<>(data, data.isEmpty() ? null : id.apply(data.getFirst()), data.isEmpty() ? null : id.apply(data.getLast()),
                found.size() > limit);
    }

    @Override
    public int deleteFinishedBefore(long time) {
        return jdbc.sql("""
                WITH deleted AS (DELETE FROM channel_messages WHERE finished_at < ? RETURNING body->>'mediaId' AS media_id),
                     files AS (DELETE FROM media WHERE id IN (SELECT media_id FROM deleted))
                SELECT count(*) FROM deleted
                """).param(time).query(Integer.class).single();
    }
}
