package ai.agent.tools;

import org.junit.jupiter.api.Test;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ToolGeneratorTest {

    private static final String VALID = "{\"name\":\"get_order_status\",\"description\":\"Status do pedido.\","
            + "\"parameters\":{\"type\":\"object\",\"properties\":{\"order_id\":{\"type\":\"string\"}},\"required\":[\"order_id\"]}}";

    private final ToolGenerator generator =
            new ToolGenerator(null, null, null, null, new SystemToolExecutor(Clock.systemUTC(), "UTC"));

    @Test
    void readsAPlainJsonObject() {
        ToolDefinition tool = generator.parse(VALID);

        assertThat(tool.name()).isEqualTo("get_order_status");
        assertThat(tool.description()).isEqualTo("Status do pedido.");
        assertThat(tool.parameters()).containsEntry("required", java.util.List.of("order_id"));
        assertThat(tool.strict()).isFalse();
    }

    @Test
    void readsTheObjectInsideACodeFence() {
        assertThat(generator.parse("Aqui está:\n```json\n" + VALID + "\n```\nPronto.").name()).isEqualTo("get_order_status");
    }

    @Test
    void readsTheObjectWithTextAround() {
        assertThat(generator.parse("Claro! " + VALID + " Espero ter ajudado.").name()).isEqualTo("get_order_status");
    }

    @Test
    void missingDescriptionBecomesEmpty() {
        assertThat(generator.parse("{\"name\":\"ping\",\"parameters\":{\"type\":\"object\",\"properties\":{}}}").description())
                .isEmpty();
    }

    @Test
    void rejectsTextWithoutJson() {
        assertThatThrownBy(() -> generator.parse("Não sei fazer isso."))
                .isInstanceOf(ToolGenerator.InvalidTool.class).hasMessageContaining("not a JSON object");
    }

    @Test
    void rejectsAnInvalidName() {
        assertThatThrownBy(() -> generator.parse("{\"name\":\"get order\",\"parameters\":{\"type\":\"object\"}}"))
                .isInstanceOf(ToolGenerator.InvalidTool.class).hasMessageContaining("Tool name");
    }

    @Test
    void rejectsTheNameOfASystemTool() {
        assertThatThrownBy(() -> generator.parse("{\"name\":\"calculate\",\"parameters\":{\"type\":\"object\"}}"))
                .isInstanceOf(ToolGenerator.InvalidTool.class).hasMessageContaining("system tool");
    }

    @Test
    void rejectsMissingParameters() {
        assertThatThrownBy(() -> generator.parse("{\"name\":\"ping\"}"))
                .isInstanceOf(ToolGenerator.InvalidTool.class).hasMessageContaining("parameters");
    }

    @Test
    void rejectsAnInvalidSchema() {
        assertThatThrownBy(() -> generator.parse("{\"name\":\"ping\",\"parameters\":{\"type\":\"object\","
                + "\"properties\":{\"x\":{\"type\":\"banana\"}}}}"))
                .isInstanceOf(ToolGenerator.InvalidTool.class).hasMessageContaining("parameters");
    }

    @Test
    void rejectsARootThatIsNotAnObject() {
        assertThatThrownBy(() -> generator.parse("{\"name\":\"ping\",\"parameters\":{\"type\":\"string\"}}"))
                .isInstanceOf(ToolGenerator.InvalidTool.class).hasMessageContaining("object");
    }

    @Test
    void internalToolNameIsRefused() {
        assertThatThrownBy(() -> generator.parse("{\"name\":\"generate_image\",\"parameters\":{\"type\":\"object\",\"properties\":{}}}"))
                .hasMessageContaining("internal tool");
    }
}
