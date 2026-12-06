package ai.agent.media;

import ai.agent.errors.NotFoundException;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.ConversationStoreContract;
import ai.agent.memory.InMemoryConversationStore;
import ai.agent.memory.MessageImage;
import ai.agent.memory.StoredMessage;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The decorator keeps every store behavior, with images moved to the media store. */
class MediaConversationStoreTest extends ConversationStoreContract {

    private static final String PNG = "iVBORw0KGgo=";
    private static final String JPEG = "/9j/4AAQ";

    private InMemoryMediaStore media;

    @Override
    protected ConversationStore fresh() {
        media = new InMemoryMediaStore(Clock.systemUTC());
        return new MediaConversationStore(new InMemoryConversationStore(), media);
    }

    @Override
    protected ConversationStore reopen() {
        return store;
    }

    private byte[] bytesOf(MessageImage image) {
        return media.find(image.mediaId()).orElseThrow().bytes();
    }

    @Test
    @Override
    protected void userMessageKeepsItsImagesAfterReopening() {
        String id = store.create();
        store.append(id, StoredMessage.user(id, "", List.of(MessageImage.inline("image/png", PNG),
                MessageImage.inline("image/jpeg", JPEG))));

        List<MessageImage> images = reopen().messages(id).getFirst().images();

        assertThat(images).extracting(MessageImage::mimeType).containsExactly("image/png", "image/jpeg");
        assertThat(images).allSatisfy(i -> assertThat(i.inMediaStore()).isTrue());
        assertThat(bytesOf(images.get(0))).isEqualTo(Base64.getDecoder().decode(PNG));
        assertThat(bytesOf(images.get(1))).isEqualTo(Base64.getDecoder().decode(JPEG));
        assertThat(media.find(images.get(0).mediaId()).orElseThrow().item())
                .satisfies(item -> {
                    assertThat(item.threadId()).isEqualTo(id);
                    assertThat(item.kind()).isEqualTo(MediaKind.IMAGE);
                });
    }

    @Test
    void messageWithoutImagesPassesUnchanged() {
        String id = store.create();
        StoredMessage message = StoredMessage.user(id, "oi");

        store.append(id, message);

        assertThat(store.messages(id)).containsExactly(message);
    }

    @Test
    void referencesAreKeptAsTheyAre() {
        String id = store.create();
        MessageImage ref = MessageImage.stored("image/png", "med_already");

        store.append(id, StoredMessage.user(id, "", List.of(ref)));

        assertThat(store.messages(id).getFirst().images()).containsExactly(ref);
    }

    @Test
    void deletingTheThreadDeletesItsMedia() {
        String id = store.create();
        store.append(id, StoredMessage.user(id, "x", List.of(MessageImage.inline("image/png", PNG))));
        String mediaId = store.messages(id).getFirst().images().getFirst().mediaId();

        store.delete(id);

        assertThat(media.find(mediaId)).isEmpty();
    }

    @Test
    void unknownThreadWritesNoMedia() {
        assertThatThrownBy(() -> store.append("thread_x",
                StoredMessage.user("thread_x", "", List.of(MessageImage.inline("image/png", PNG)))))
                .isInstanceOf(NotFoundException.class);
    }
}
