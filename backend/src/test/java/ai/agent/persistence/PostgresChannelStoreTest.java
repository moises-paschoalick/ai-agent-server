package ai.agent.persistence;

import ai.agent.channels.ChannelMessage;
import ai.agent.channels.ChannelStore;
import ai.agent.channels.ChannelStoreContract;
import ai.agent.media.MediaKind;
import ai.agent.media.MediaStore;
import ai.agent.memory.ConversationStore;
import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    @Test
    void aMessageSavedWhenItsMediaWasATelegramTypeIsStillRead() {
        String media = "{\"kind\":\"AUDIO\",\"fileId\":\"f1\",\"mimeType\":\"audio/ogg\",\"size\":10,\"duration\":4,\"name\":null}";
        var jdbc = PostgresTestDatabase.shared().jdbc();
        jdbc.sql("INSERT INTO channel_contacts (channel_id, contact_id, name) VALUES ('chn_1', '7', 'Ana') ON CONFLICT DO NOTHING").update();
        jdbc.sql("INSERT INTO channel_messages (id, channel_id, contact_id, bot_id, update_id, body) VALUES ('chm_old', 'chn_1', '7', 10, 1, ?::json)")
                .param("""
                        {"id":"chm_old","channelId":"chn_1","botId":10,"updateId":1,"contactId":"7","contactName":"Ana","text":"","createdAt":100,
                        "threadId":null,"userMessageId":null,"inbound":"QUEUED","inboundError":null,"attempt":1,"runId":null,"runStatus":null,
                        "runError":null,"output":"PENDING","outputError":null,"partsSent":0,"cancelRequested":false,"finishedAt":null,
                        "media":%s,"mediaRead":false,"audio":null,"audioError":null,"mediaId":null}""".formatted(media)).update();

        assertThat(store.message("chm_old")).map(ChannelMessage::media)
                .contains(new ChannelMessage.Media(MediaKind.AUDIO, "f1", "audio/ogg", 10L, 4, null));
        store.update("chm_old", m -> m.withText("oi"));
        assertThat(jdbc.sql("SELECT (body::jsonb->'media') = ?::jsonb FROM channel_messages WHERE id = 'chm_old'").param(media)
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void aBotStillBelongsToOneChannel() {
        var jdbc = PostgresTestDatabase.shared().jdbc();
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO channels (id, bot_id, created_at, body) VALUES ('chn_2', 10, 1, '{}')").update())
                .isInstanceOf(DuplicateKeyException.class);
    }
}
