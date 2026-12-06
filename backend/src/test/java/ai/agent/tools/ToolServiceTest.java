package ai.agent.tools;

import dev.langchain4j.agent.tool.ToolSpecification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

class ToolServiceTest {

    @TempDir
    Path dir;

    @Test
    void specificationsIncludeDynamicAndSystemTools() {
        Clock clock = Clock.systemUTC();
        ToolService service = new ToolService(new FileToolRepository(dir.toString(), clock),
                new SystemToolExecutor(clock, "America/Sao_Paulo"));

        assertThat(service.specifications()).extracting(ToolSpecification::name)
                .containsExactly("get_weather", "get_order_status", "list_orders", "calculate", "convert_timezone", "date_calc", "get_current_datetime");
    }

    @Test
    void internalToolNameIsReservedEvenWhileTheToolIsOff() {
        Clock clock = Clock.systemUTC();
        ToolService service = new ToolService(new FileToolRepository(dir.toString(), clock),
                new SystemToolExecutor(clock, "UTC"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.create(
                        new ToolDefinition.Request("generate_image", null, null, null)))
                .isInstanceOf(ai.agent.errors.ConflictException.class);
        assertThat(service.list()).extracting(ToolView::name).doesNotContain("generate_image");
    }
}
