package com.agentcore.tools;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SystemToolExecutorTest {

    private final SystemToolExecutor executor = new SystemToolExecutor(
            Clock.fixed(Instant.parse("2026-10-25T17:05:00Z"), ZoneOffset.UTC), "America/Sao_Paulo");

    @Test
    void currentDateTimeUsesTheConfiguredZone() {
        assertThat(executor.execute("get_current_datetime", "{}")).isEqualTo("2026-10-25T14:05:00-03:00");
    }

    @Test
    void declaresTheDateTimeToolWithoutParameters() {
        assertThat(executor.isSystem("get_current_datetime")).isTrue();
        assertThat(executor.definitions().getFirst().parameters()).containsEntry("type", "object");
    }

    @Test
    void unknownToolIsRejected() {
        assertThatThrownBy(() -> executor.execute("nope", "{}")).isInstanceOf(IllegalArgumentException.class);
    }
}
