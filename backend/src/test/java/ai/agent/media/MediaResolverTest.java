package ai.agent.media;

import ai.agent.memory.MessageImage;
import org.junit.jupiter.api.Test;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

class MediaResolverTest {

    private final InMemoryMediaStore media = new InMemoryMediaStore(Clock.systemUTC());
    private final MediaResolver resolver = new MediaResolver(media);

    @Test
    void storedImageResolvesFromTheMediaStore() {
        MediaItem item = media.save("thread_1", MediaKind.IMAGE, "image/png", new byte[] {1, 2, 3});
        MessageImage image = MessageImage.stored("image/png", item.id());

        assertThat(resolver.base64(image)).contains("AQID");
        assertThat(resolver.dataUrl(image)).contains("data:image/png;base64,AQID");
        assertThat(MediaResolver.historyUrl(image)).isEqualTo("/media/" + item.id());
    }

    @Test
    void inlineImageResolvesToItsOwnData() {
        MessageImage image = MessageImage.inline("image/jpeg", "/9j/4AAQ");

        assertThat(resolver.base64(image)).contains("/9j/4AAQ");
        assertThat(resolver.dataUrl(image)).contains("data:image/jpeg;base64,/9j/4AAQ");
        assertThat(MediaResolver.historyUrl(image)).isEqualTo("data:image/jpeg;base64,/9j/4AAQ");
        assertThat(MediaResolver.inlineOnly().base64(image)).contains("/9j/4AAQ");
    }

    @Test
    void referenceWithoutMediaIsEmpty() {
        MessageImage image = MessageImage.stored("image/png", "med_gone");

        assertThat(resolver.base64(image)).isEmpty();
        assertThat(resolver.dataUrl(image)).isEmpty();
        assertThat(MediaResolver.inlineOnly().base64(image)).isEmpty();
        assertThat(MediaResolver.historyUrl(image)).isEqualTo("/media/med_gone");
    }
}
