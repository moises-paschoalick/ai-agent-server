package ai.agent.assistants;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What every {@link AssistantRepository} does, whatever the storage. {@link #reopen()} reads the
 * same data through a new instance, as after a restart.
 */
public abstract class AssistantRepositoryContract {

    protected AssistantRepository repository;

    /** An empty repository. */
    protected abstract AssistantRepository fresh();

    /** A new instance over the data of the last {@link #fresh()}. */
    protected abstract AssistantRepository reopen();

    @BeforeEach
    void open() {
        repository = fresh();
    }

    private static Assistant assistant(String id, long createdAt) {
        return new Assistant(id, createdAt, "n", null, "stub:m", "i",
                List.of(AssistantTool.function("ping", null, Map.of("type", "object", "properties", Map.of()), null)),
                Map.of("k", "v"), 0.3, null, null);
    }

    @Test
    void savedAssistantsSurviveAReopen() {
        repository.save(assistant("asst_1", 1));
        repository.save(assistant("asst_2", 2));
        repository.delete("asst_1");

        AssistantRepository reopened = reopen();
        assertThat(reopened.findAll()).extracting(Assistant::id).containsExactly("asst_2");
        assertThat(reopened.find("asst_2")).contains(assistant("asst_2", 2));
    }

    @Test
    void everyFieldRoundTrips() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("city", Map.of("type", "string", "description", "City name"));
        properties.put("unit", Map.of("type", "string", "enum", List.of("celsius", "fahrenheit")));
        properties.put("days", Map.of("type", "integer", "minimum", 1, "maximum", 7));
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("type", "object");
        parameters.put("properties", properties);
        parameters.put("required", List.of("city"));
        parameters.put("additionalProperties", false);
        Map<String, String> metadata = new LinkedHashMap<>();
        for (int i = 1; i <= 16; i++) {
            metadata.put("key" + i, "value " + i);
        }
        Assistant full = new Assistant("asst_full", 1_793_000_000L, "Weather", "Answers about the weather",
                "openai:gpt-5.4-mini", "Use get_weather before answering.",
                List.of(AssistantTool.function("get_weather", "Current weather in a city", parameters, true)),
                metadata, 0.2, 0.9,
                JsonMapper.builder().build().readTree("{\"type\":\"json_schema\",\"json_schema\":{\"name\":\"w\",\"strict\":true}}"),
                false);
        repository.save(full);

        Assistant read = reopen().find("asst_full").orElseThrow();
        assertThat(read).isEqualTo(full);
        assertThat(((Map<?, ?>) read.tools().getFirst().function().parameters().get("properties")).keySet().stream().map(String::valueOf).toList())
                .containsExactly("city", "unit", "days");
    }

    @Test
    void aSystemToolDeclarationWithoutParametersRoundTrips() {
        Assistant declared = new Assistant("asst_decl", 1L, null, null, "stub:stub-model", null,
                List.of(AssistantTool.function("calculate", null, null, null)), null, null, null, null);
        repository.save(declared);

        assertThat(reopen().find("asst_decl")).contains(declared);
    }

    @Test
    void listIsInCreationOrderAndAReplaceKeepsThePlace() {
        repository.save(assistant("asst_c", 3));
        repository.save(assistant("asst_a", 1));
        repository.save(assistant("asst_b", 2));
        repository.save(new Assistant("asst_c", 3, "renamed", null, "stub:m", "i", List.of(), Map.of(), null, null, null));

        assertThat(repository.findAll()).extracting(Assistant::id).containsExactly("asst_c", "asst_a", "asst_b");
        assertThat(reopen().findAll()).extracting(Assistant::id).containsExactly("asst_c", "asst_a", "asst_b");
        assertThat(repository.find("asst_c")).get().extracting(Assistant::name).isEqualTo("renamed");
    }

    @Test
    void deleteReportsWhetherTheAssistantExisted() {
        repository.save(assistant("asst_1", 1));

        assertThat(repository.delete("asst_1")).isTrue();
        assertThat(repository.delete("asst_1")).isFalse();
        assertThat(repository.find("asst_1")).isEmpty();
    }
}
