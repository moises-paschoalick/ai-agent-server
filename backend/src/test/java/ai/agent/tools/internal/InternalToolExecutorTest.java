package ai.agent.tools.internal;

import ai.agent.tools.ToolDefinition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InternalToolExecutorTest {

    private static InternalTool tool(String name) {
        return new InternalTool() {
            @Override
            public ToolDefinition definition() {
                return new ToolDefinition(name, "d", Map.of("type", "object"), false);
            }

            @Override
            public InternalToolResult execute(InternalToolCall call) {
                return InternalToolResult.success("ran " + call.argumentsJson(), List.of());
            }
        };
    }

    @Test
    void activeToolsAreListedByNameAndRun() {
        InternalToolExecutor executor = new InternalToolExecutor(List.of(tool("generate_image")));

        assertThat(executor.definitions()).extracting(ToolDefinition::name).containsExactly("generate_image");
        assertThat(executor.isInternal("generate_image")).isTrue();
        assertThat(executor.execute("generate_image", new InternalToolCall("t", "{}", 0)).text()).isEqualTo("ran {}");
    }

    @Test
    void namesAreReservedEvenWithNothingActive() {
        InternalToolExecutor none = InternalToolExecutor.none();

        assertThat(none.definitions()).isEmpty();
        assertThat(none.isInternal("generate_image")).isFalse();
        assertThat(none.isReserved("generate_image")).isTrue();
        assertThat(none.reservedNames()).contains("generate_image");
        assertThat(none.isReserved("calculate")).isFalse();
    }

    @Test
    void unknownToolFails() {
        assertThatThrownBy(() -> InternalToolExecutor.none().execute("generate_image", new InternalToolCall("t", "{}", 0)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failureUsesTheSystemToolErrorForm() {
        assertThat(InternalToolResult.failure("x.").text()).isEqualTo("Error: x.");
        assertThat(InternalToolResult.failure("x.").media()).isEmpty();
    }
}
