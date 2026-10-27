package com.agentcore.assistants;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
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
        AssistantRepository repository = new AssistantRepository(true, dir.toString(), Clock.systemUTC());
        repository.save(assistant("asst_1", 1));
        repository.save(assistant("asst_2", 2));
        repository.delete("asst_1");

        AssistantRepository reopened = new AssistantRepository(true, dir.toString(), Clock.systemUTC());
        assertThat(reopened.findAll()).extracting(Assistant::id).containsExactly("asst_2");
        assertThat(reopened.find("asst_2")).contains(assistant("asst_2", 2));
        assertThat(dir.resolve("assistants.json")).exists();
    }

    @Test
    void memoryOnlyWritesNothing() {
        AssistantRepository repository = new AssistantRepository(false, dir.toString(), Clock.systemUTC());
        repository.save(assistant("asst_1", 1));

        assertThat(repository.findAll()).hasSize(1);
        assertThat(dir.resolve("assistants.json")).doesNotExist();
        assertThat(new AssistantRepository(false, dir.toString(), Clock.systemUTC()).findAll()).isEmpty();
    }

    @Test
    void listIsInCreationOrder() {
        AssistantRepository repository = new AssistantRepository(false, dir.toString(), Clock.systemUTC());
        repository.save(assistant("asst_a", 1));
        repository.save(assistant("asst_b", 2));
        repository.save(assistant("asst_a", 1));

        assertThat(repository.findAll()).extracting(Assistant::id).containsExactly("asst_a", "asst_b");
    }
}
