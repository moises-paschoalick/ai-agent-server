package ai.agent.llm;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.util.Comparator;
import java.util.List;

/**
 * Curated transcription and speech models ({@code audio-models.json}, written by hand), recommended
 * first. A missing or invalid file leaves both lists empty and logs a warning.
 */
@Slf4j
@Component
public class AudioModels {

    static final String FILE = "audio-models.json";

    public record AudioModel(String id, boolean recommended, String note) {}

    public record Lists(List<AudioModel> transcription, List<AudioModel> speech) {}

    private final Lists lists;

    public AudioModels() {
        this(AudioModels.class.getClassLoader().getResourceAsStream(FILE));
    }

    AudioModels(InputStream in) {
        Lists read = new Lists(List.of(), List.of());
        if (in == null) {
            log.warn("{} not found: no curated audio models", FILE);
        } else {
            try (in) {
                Lists file = JsonMapper.builder().build().readValue(in, Lists.class);
                read = new Lists(sorted(file.transcription()), sorted(file.speech()));
            } catch (Exception e) {
                log.warn("{} could not be read: no curated audio models ({})", FILE, e.getClass().getSimpleName());
            }
        }
        this.lists = read;
    }

    private static List<AudioModel> sorted(List<AudioModel> models) {
        return models == null ? List.of() : models.stream()
                .sorted(Comparator.comparing(AudioModel::recommended).reversed())
                .toList();
    }

    public Lists lists() {
        return lists;
    }
}
