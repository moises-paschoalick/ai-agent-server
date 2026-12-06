package ai.agent.media;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** Behavior shared by every MediaStore. */
public abstract class MediaStoreContract {

    protected MediaStore store;

    /** A new store with no media. */
    protected abstract MediaStore fresh();

    /** A thread id the store accepts (the Postgres store needs the thread row). */
    protected abstract String thread();

    @BeforeEach
    void setUp() {
        store = fresh();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void savedMediaIsReadBackWithTheSameBytesAndType() {
        String thread = thread();
        MediaItem item = store.save(thread, MediaKind.IMAGE, "image/png", bytes("png-bytes"));

        assertThat(item.id()).startsWith("med_").hasSize(28);
        assertThat(item.threadId()).isEqualTo(thread);
        assertThat(item.size()).isEqualTo(9);
        assertThat(store.find(item.id())).hasValueSatisfying(c -> {
            assertThat(c.item()).isEqualTo(item);
            assertThat(c.bytes()).isEqualTo(bytes("png-bytes"));
        });
    }

    @Test
    void sameBytesTwiceGetTwoIds() {
        String thread = thread();
        MediaItem first = store.save(thread, MediaKind.IMAGE, "image/png", bytes("same"));
        MediaItem second = store.save(thread, MediaKind.IMAGE, "image/png", bytes("same"));

        assertThat(first.id()).isNotEqualTo(second.id());
    }

    @Test
    void audioKindIsKept() {
        MediaItem item = store.save(thread(), MediaKind.AUDIO, "audio/mpeg", bytes("mp3"));

        assertThat(store.find(item.id())).hasValueSatisfying(c -> assertThat(c.item().kind()).isEqualTo(MediaKind.AUDIO));
    }

    @Test
    void deletingOneFileKeepsTheOthersOfTheThread() {
        String thread = thread();
        MediaItem pdf = store.save(thread, MediaKind.DOCUMENT, "application/pdf", bytes("pdf"));
        MediaItem other = store.save(thread, MediaKind.AUDIO, "audio/ogg", bytes("ogg"));
        assertThat(store.find(pdf.id())).hasValueSatisfying(c -> assertThat(c.item().kind()).isEqualTo(MediaKind.DOCUMENT));

        store.delete(pdf.id());
        store.delete("med_nope");
        assertThat(store.find(pdf.id())).isEmpty();
        assertThat(store.find(other.id())).isPresent();
    }

    @Test
    void unknownIdIsEmpty() {
        assertThat(store.find("med_nope")).isEmpty();
    }

    @Test
    void deleteThreadRemovesOnlyThatThreadsMedia() {
        String a = thread();
        String b = thread();
        MediaItem ofA = store.save(a, MediaKind.IMAGE, "image/png", bytes("a"));
        MediaItem ofB = store.save(b, MediaKind.IMAGE, "image/png", bytes("b"));

        store.deleteThread(a);
        store.deleteThread("thread_without_media");

        assertThat(store.find(ofA.id())).isEmpty();
        assertThat(store.find(ofB.id())).isPresent();
    }
}
