package com.agentcore.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolRepositoryTest {

    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(1_790_000_000L), ZoneOffset.UTC);

    @TempDir
    Path dir;

    private ToolRepository open() {
        return new FileToolRepository(dir.toString(), CLOCK);
    }

    private static ToolDefinition ping() {
        return new ToolDefinition("ping", "p", ToolDefinition.emptyParameters(), false);
    }

    @Test
    void firstStartCopiesTheSeed() {
        ToolRepository repository = open();

        assertThat(repository.findAll()).extracting(ToolDefinition::name)
                .containsExactly("get_weather", "get_order_status", "list_orders");
        assertThat(dir.resolve("tools.json")).exists();
        assertThat(dir.resolve("tools.json.tmp")).doesNotExist();
    }

    @Test
    void restartKeepsCreatedAndRemovedTools() {
        ToolRepository repository = open();
        repository.save(ping());
        repository.delete("get_weather");

        assertThat(open().findAll()).extracting(ToolDefinition::name)
                .containsExactly("get_order_status", "list_orders", "ping");
    }

    @Test
    void restartKeepsTheSchemaUnchanged() {
        ToolRepository repository = open();
        ToolDefinition listOrders = repository.find("list_orders").orElseThrow();

        assertThat(open().find("list_orders")).contains(listOrders);
    }

    @Test
    void unreadableFileStartsEmptyAndIsBackedUpOnFirstWrite() throws Exception {
        Files.writeString(dir.resolve("tools.json"), "{not json");

        ToolRepository repository = open();
        assertThat(repository.findAll()).isEmpty();
        assertThat(Files.readString(dir.resolve("tools.json"))).isEqualTo("{not json");

        repository.save(ping());

        Path backup = dir.resolve("tools.json.invalid-1790000000");
        assertThat(Files.readString(backup)).isEqualTo("{not json");
        assertThat(open().findAll()).extracting(ToolDefinition::name).containsExactly("ping");
    }

    @Test
    void deleteOfUnknownToolReportsFalse() {
        assertThat(open().delete("nope")).isFalse();
    }

    @Test
    void emptyParametersShape() {
        assertThat(ToolDefinition.emptyParameters()).isEqualTo(Map.of("type", "object", "properties", Map.of()));
    }
}
