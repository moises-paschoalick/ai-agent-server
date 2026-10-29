package com.agentcore.assistants;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AssistantRepositoryTest {

    @TempDir
    Path dir;

    private static Assistant assistant(String id, long createdAt) {
        return new Assistant(id, createdAt, "n", null, "stub:m", "i",
                List.of(AssistantTool.function("ping", null, Map.of("type", "object", "properties", Map.of()), null)),
                Map.of("k", "v"), 0.3, null, null);
    }

    @Test
    void restartKeepsAssistantsWhenPersisting() {
        AssistantRepository repository = new FileAssistantRepository(true, dir.toString(), Clock.systemUTC());
        repository.save(assistant("asst_1", 1));
        repository.save(assistant("asst_2", 2));
        repository.delete("asst_1");

        AssistantRepository reopened = new FileAssistantRepository(true, dir.toString(), Clock.systemUTC());
        assertThat(reopened.findAll()).extracting(Assistant::id).containsExactly("asst_2");
        assertThat(reopened.find("asst_2")).contains(assistant("asst_2", 2));
        assertThat(dir.resolve("assistants.json")).exists();
    }

    @Test
    void restartKeepsEveryField() {
        Map<String, Object> parameters = Map.of(
                "type", "object",
                "properties", Map.of(
                        "city", Map.of("type", "string", "description", "City name"),
                        "unit", Map.of("type", "string", "enum", List.of("celsius", "fahrenheit")),
                        "days", Map.of("type", "integer", "minimum", 1, "maximum", 7)),
                "required", List.of("city"),
                "additionalProperties", false);
        Map<String, String> metadata = new LinkedHashMap<>();
        for (int i = 1; i <= 16; i++) {
            metadata.put("key" + i, "value " + i);
        }
        Assistant full = new Assistant("asst_full", 1_793_000_000L, "Weather", "Answers about the weather",
                "openai:gpt-5.4-mini", "Use get_weather before answering.",
                List.of(AssistantTool.function("get_weather", "Current weather in a city", parameters, true)),
                metadata, 0.2, 0.9,
                JsonMapper.builder().build().readTree("{\"type\":\"json_schema\",\"json_schema\":{\"name\":\"w\",\"strict\":true}}"));

        new FileAssistantRepository(true, dir.toString(), Clock.systemUTC()).save(full);

        assertThat(new FileAssistantRepository(true, dir.toString(), Clock.systemUTC()).find("asst_full")).contains(full);
    }

    @Test
    void restartKeepsASystemToolDeclarationWithoutParameters() {
        Assistant declared = new Assistant("asst_decl", 1L, null, null, "stub:stub-model", null,
                List.of(AssistantTool.function("calculate", null, null, null)), null, null, null, null);
        new FileAssistantRepository(true, dir.toString(), Clock.systemUTC()).save(declared);

        assertThat(new FileAssistantRepository(true, dir.toString(), Clock.systemUTC()).find("asst_decl")).contains(declared);
    }

    @Test
    void restartKeepsCreationOrder() {
        AssistantRepository repository = new FileAssistantRepository(true, dir.toString(), Clock.systemUTC());
        repository.save(assistant("asst_c", 3));
        repository.save(assistant("asst_a", 1));
        repository.save(assistant("asst_b", 2));

        AssistantRepository reopened = new FileAssistantRepository(true, dir.toString(), Clock.systemUTC());
        assertThat(reopened.findAll()).extracting(Assistant::id).containsExactly("asst_c", "asst_a", "asst_b");
    }

    @Test
    void memoryOnlyWritesNothing() {
        AssistantRepository repository = new FileAssistantRepository(false, dir.toString(), Clock.systemUTC());
        repository.save(assistant("asst_1", 1));

        assertThat(repository.findAll()).hasSize(1);
        assertThat(dir.resolve("assistants.json")).doesNotExist();
        assertThat(new FileAssistantRepository(false, dir.toString(), Clock.systemUTC()).findAll()).isEmpty();
    }

    @Test
    void listIsInCreationOrder() {
        AssistantRepository repository = new FileAssistantRepository(false, dir.toString(), Clock.systemUTC());
        repository.save(assistant("asst_a", 1));
        repository.save(assistant("asst_b", 2));
        repository.save(assistant("asst_a", 1));

        assertThat(repository.findAll()).extracting(Assistant::id).containsExactly("asst_a", "asst_b");
    }
}
