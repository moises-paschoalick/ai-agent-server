package ai.agent.assistants;

import ai.agent.tools.SystemToolExecutor;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssistantToolPolicyTest {

    private static final SystemToolExecutor SYSTEM = new SystemToolExecutor(Clock.systemUTC(), "UTC");
    private static final List<AssistantTool> TOOLS = List.of(
            AssistantTool.function("get_weather", "Weather", Map.of("type", "object", "properties", Map.of()), null),
            AssistantTool.function("calculate", null, null, null));

    @Test
    void declarationsNeverBecomeClientTools() {
        for (String mode : List.of("all", "DECLARED")) {
            var tools = new AssistantToolPolicy(SYSTEM, mode).resolve(TOOLS);
            assertThat(tools.clientTools()).extracting("name").containsExactly("get_weather");
        }
    }

    @Test
    void modeDecidesTheSystemTools() {
        var all = new AssistantToolPolicy(SYSTEM, "all").resolve(TOOLS).systemTools();
        var declared = new AssistantToolPolicy(SYSTEM, "declared").resolve(TOOLS).systemTools();

        assertThat(all.allows("get_current_datetime")).isTrue();
        assertThat(declared.allows("calculate")).isTrue();
        assertThat(declared.allows("get_current_datetime")).isFalse();
    }

    @Test
    void invalidModeStopsTheStartup() {
        assertThatThrownBy(() -> new AssistantToolPolicy(SYSTEM, "some"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("agent.tools.system-mode");
    }

    private static final ai.agent.tools.internal.InternalToolExecutor IMAGE_ON = new ai.agent.tools.internal.InternalToolExecutor(
            List.of(new ai.agent.tools.internal.GenerateImageTool("1024x1024", 2, java.time.Duration.ofSeconds(1), size -> null)));
    private static final AssistantTool GENERATE_IMAGE = AssistantTool.function("generate_image", null, null, null);

    @Test
    void internalToolsOnlyWhenDeclaredEvenInModeAll() {
        var without = new AssistantToolPolicy(SYSTEM, IMAGE_ON, "all").resolve(TOOLS);
        var with = new AssistantToolPolicy(SYSTEM, IMAGE_ON, "all")
                .resolve(List.of(TOOLS.get(0), GENERATE_IMAGE));

        assertThat(without.internalTools().allows("generate_image")).isFalse();
        assertThat(with.internalTools().allows("generate_image")).isTrue();
        assertThat(with.clientTools()).extracting("name").containsExactly("get_weather");
    }

    @Test
    void declarationOfAnInactiveInternalToolIsNeitherOfferedNorAClientTool() {
        var tools = new AssistantToolPolicy(SYSTEM, "all").resolve(List.of(TOOLS.get(0), GENERATE_IMAGE));

        assertThat(tools.clientTools()).extracting("name").containsExactly("get_weather");
        assertThat(tools.internalTools().allows("generate_image")).isFalse();
    }
}
