package ai.agent.llm;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class AudioModelsTest {

    private static AudioModels read(String json) {
        return new AudioModels(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void recommendedFirst() {
        AudioModels models = read("""
                {"transcription":[{"id":"a:old","recommended":false,"note":"x"},{"id":"a:best","recommended":true,"note":"y"}],
                 "speech":[]}""");

        assertThat(models.lists().transcription()).extracting(AudioModels.AudioModel::id).containsExactly("a:best", "a:old");
        assertThat(models.lists().speech()).isEmpty();
    }

    @Test
    void invalidOrMissingFileGivesEmptyLists() {
        assertThat(read("not json").lists().transcription()).isEmpty();
        assertThat(new AudioModels(null).lists().speech()).isEmpty();
    }

    @Test
    void theShippedListHasARecommendedModelOfEachKind() {
        AudioModels.Lists lists = new AudioModels().lists();

        assertThat(lists.transcription().getFirst().recommended()).isTrue();
        assertThat(lists.speech().getFirst().recommended()).isTrue();
    }
}
