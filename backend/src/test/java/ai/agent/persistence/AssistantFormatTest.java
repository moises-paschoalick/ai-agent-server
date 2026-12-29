package ai.agent.persistence;

import ai.agent.assistants.Assistant;
import ai.agent.assistants.FileSearch;
import ai.agent.assistants.McpItem;
import ai.agent.runs.Run;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Saved assistants and runs across versions: before the knowledge bases, and back to that version. */
class AssistantFormatTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Assistant ASSISTANT = new Assistant("asst_1", 1, "Loja", null, "stub:stub-model", null, List.of(), Map.of(),
            null, null, null, true, new FileSearch(true, 8, 0.4, "auto", List.of("vs_a")), List.of(new McpItem("exa", "mcps_1", List.of("search")), new McpItem("other", "mcps_2", null)));

    /** The columns of the previous version. */
    private record Before(String id, long createdAt, String name, String model, Boolean parallelToolCalls) {}

    @Test
    void withoutTheFieldThereIsNoSearch() {
        ObjectNode old = (ObjectNode) JSON.readTree(Json.write(ASSISTANT));
        old.remove("fileSearch");
        old.remove("mcp");
        assertThat(Json.read(old.toString(), Assistant.class).mcp()).isEmpty();
        assertThat(Json.read(old.toString(), Assistant.class).fileSearch()).isEqualTo(FileSearch.none());
        assertThat(Json.read("{\"id\":\"run_1\",\"createdAt\":1,\"expiresAt\":2,\"status\":\"completed\"}", Run.class).fileSearch()).isEqualTo(FileSearch.none());
    }

    @Test
    void theFieldRoundTripsAndThePreviousVersionIgnoresIt() {
        String saved = Json.write(ASSISTANT);
        assertThat(Json.read(saved, Assistant.class)).isEqualTo(ASSISTANT);
        assertThat(Json.read(saved, Before.class)).isEqualTo(new Before("asst_1", 1, "Loja", "stub:stub-model", true));
    }
}
