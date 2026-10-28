package com.agentcore.tools.system;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConvertTimezoneToolTest {

    private final ConvertTimezoneTool tool = new ConvertTimezoneTool(
            Clock.fixed(Instant.parse("2026-10-27T18:00:00.250Z"), ZoneOffset.UTC), ZoneId.of("America/Sao_Paulo"));

    @Test
    void localDateTimeIsReadInFrom() {
        assertThat(tool.execute("{\"datetime\":\"2026-10-27T15:00:00\",\"from\":\"America/Sao_Paulo\",\"to\":\"Europe/Lisbon\"}"))
                .isEqualTo("2026-10-27T18:00:00Z");
        // without "from", the server zone
        assertThat(tool.execute("{\"datetime\":\"2026-10-27T15:00:00\",\"to\":\"Asia/Tokyo\"}"))
                .isEqualTo("2026-10-28T03:00:00+09:00");
    }

    @Test
    void anOffsetWinsOverFrom() {
        assertThat(tool.execute("{\"datetime\":\"2026-07-01T12:00:00+02:00\",\"from\":\"Asia/Tokyo\",\"to\":\"America/Sao_Paulo\"}"))
                .isEqualTo("2026-07-01T07:00:00-03:00");
    }

    @Test
    void emptyDateTimeIsNow() {
        assertThat(tool.execute("{\"to\":\"America/Sao_Paulo\"}")).isEqualTo("2026-10-27T15:00:00-03:00");
    }

    @Test
    void invalidInput() {
        assertThatThrownBy(() -> tool.execute("{\"to\":\"Mars/Base\"}")).hasMessageContaining("Mars/Base");
        assertThatThrownBy(() -> tool.execute("{\"datetime\":\"amanhã\",\"to\":\"UTC\"}")).hasMessageContaining("ISO 8601");
        assertThatThrownBy(() -> tool.execute("{}")).hasMessageContaining("to is required");
    }
}
