package com.agentcore.tools.system;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DateCalcToolTest {

    // 2026-10-28 01:30 UTC is still 2026-10-27 in São Paulo
    private final DateCalcTool tool = new DateCalcTool(
            Clock.fixed(Instant.parse("2026-10-28T01:30:00Z"), ZoneOffset.UTC), ZoneId.of("America/Sao_Paulo"));

    @Test
    void businessDaysSkipChristmasAndTheWeekend() {
        assertThat(tool.execute("{\"operation\":\"add\",\"date\":\"2026-12-18\",\"amount\":5,\"unit\":\"business_days\"}"))
                .isEqualTo("{\"result\":\"2026-12-28\",\"weekday\":\"monday\"}");
    }

    @Test
    void goodFridayIsAHoliday() {
        assertThat(tool.execute("{\"operation\":\"add\",\"date\":\"2027-03-25\",\"amount\":1,\"unit\":\"business_days\"}"))
                .contains("\"2027-03-29\"");
        assertThat(tool.execute("{\"operation\":\"add\",\"date\":\"2027-03-25\",\"amount\":1,\"unit\":\"business_days\",\"holidays\":\"none\"}"))
                .contains("\"2027-03-26\"");
    }

    @Test
    void businessDaysBackwards() {
        assertThat(tool.execute("{\"operation\":\"add\",\"date\":\"2026-12-28\",\"amount\":-5,\"unit\":\"business_days\"}"))
                .contains("\"2026-12-18\"");
    }

    @Test
    void diffInDaysAndBusinessDays() {
        assertThat(tool.execute("{\"operation\":\"diff\",\"start\":\"2026-10-27\",\"end\":\"2026-12-25\",\"unit\":\"days\"}"))
                .isEqualTo("{\"result\":59,\"weekday\":null}");
        // Mon 21 to Fri 25 Dec 2026: 22, 23, 24 (25 is Christmas)
        assertThat(tool.execute("{\"operation\":\"diff\",\"start\":\"2026-12-21\",\"end\":\"2026-12-25\",\"unit\":\"business_days\"}"))
                .contains("\"result\":3");
        assertThat(tool.execute("{\"operation\":\"diff\",\"start\":\"2026-12-25\",\"end\":\"2026-12-21\",\"unit\":\"business_days\"}"))
                .contains("\"result\":-3");
        assertThat(tool.execute("{\"operation\":\"diff\",\"start\":\"2026-01-31\",\"end\":\"2026-03-30\",\"unit\":\"months\"}"))
                .contains("\"result\":1");
    }

    @Test
    void endOfMonthAndEmptyDateIsTodayInTheServerZone() {
        assertThat(tool.execute("{\"operation\":\"add\",\"date\":\"2027-01-31\",\"amount\":1,\"unit\":\"months\"}"))
                .contains("\"2027-02-28\"");
        assertThat(tool.execute("{\"operation\":\"add\",\"amount\":0,\"unit\":\"days\"}"))
                .isEqualTo("{\"result\":\"2026-10-27\",\"weekday\":\"tuesday\"}");
    }

    @Test
    void errorsCiteTheExpectedFormat() {
        assertThatThrownBy(() -> tool.execute("{\"operation\":\"add\",\"date\":\"31/12/2026\",\"amount\":1,\"unit\":\"days\"}"))
                .hasMessageContaining("YYYY-MM-DD");
        assertThatThrownBy(() -> tool.execute("{\"operation\":\"diff\",\"unit\":\"years\"}")).hasMessageContaining("unit for diff");
        assertThatThrownBy(() -> tool.execute("{\"operation\":\"add\",\"unit\":\"days\"}")).hasMessageContaining("amount is required");
        assertThatThrownBy(() -> tool.execute("{\"operation\":\"sub\",\"unit\":\"days\"}")).hasMessageContaining("'add' or 'diff'");
    }

    @Test
    void holidaysOf2025To2028() {
        assertThat(BrazilHolidays.easter(2025)).isEqualTo(LocalDate.of(2025, 4, 20));
        assertThat(BrazilHolidays.easter(2026)).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(BrazilHolidays.easter(2027)).isEqualTo(LocalDate.of(2027, 3, 28));
        assertThat(BrazilHolidays.easter(2028)).isEqualTo(LocalDate.of(2028, 4, 16));
        assertThat(BrazilHolidays.isHoliday(LocalDate.of(2026, 4, 3))).isTrue(); // Good Friday
        assertThat(BrazilHolidays.isHoliday(LocalDate.of(2026, 11, 20))).isTrue(); // Consciência Negra
        assertThat(BrazilHolidays.isHoliday(LocalDate.of(2026, 2, 17))).isFalse(); // Carnival is optional
        assertThat(BrazilHolidays.isHoliday(LocalDate.of(2026, 6, 4))).isFalse(); // Corpus Christi is optional
    }
}
