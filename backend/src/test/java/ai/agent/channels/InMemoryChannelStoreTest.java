package ai.agent.channels;

import ai.agent.media.InMemoryMediaStore;
import ai.agent.media.MediaStore;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.InMemoryConversationStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryChannelStoreTest extends ChannelStoreContract {

    @TempDir
    Path dir;

    private final ConversationStore conversations = new InMemoryConversationStore();

    private final MediaStore media = new InMemoryMediaStore(Clock.systemUTC());

    private ChannelStore open(Path path) {
        return new InMemoryChannelStore(path.toString(), Clock.systemUTC(), conversations::exists, media::delete);
    }

    @Override
    protected ChannelStore fresh() {
        return open(dir);
    }

    @Override
    protected ConversationStore conversations() {
        return conversations;
    }

    @Override
    protected MediaStore media() {
        return media;
    }

    @Test
    void aChannelSavedBeforeMediaExistedAnswersOnlyText() throws Exception {
        Path file = dir.resolve(InMemoryChannelStore.FILE_NAME);
        String json = Files.readString(file);
        String old = json.replaceAll("(?s),\\s*\"media\"\\s*:\\s*\\{.*?}", "");
        assertThat(old).isNotEqualTo(json);
        Files.writeString(file, old);

        assertThat(open(dir).channels()).extracting(Channel::media).containsExactly(MediaSettings.NONE);
    }

    @Test
    void channelsSurviveARestartAndMessagesDoNot() {
        store.receive(ChannelMessage.received("chm_1", channel("chn_1", 10), 1, "1", "Ana", "oi", null, 100));

        ChannelStore reopened = open(dir);
        assertThat(reopened.channels()).isEqualTo(store.channels()).hasSize(1);
        assertThat(reopened.unfinished()).isEmpty();
    }
}
