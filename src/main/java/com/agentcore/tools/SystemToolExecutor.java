package com.agentcore.tools;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Tools executed by the server itself. They are declared here, not in the catalog file,
 * and cannot be edited or removed through the API.
 */
@Component
public class SystemToolExecutor {

    public static final String CURRENT_DATE_TIME = "get_current_datetime";

    private static final List<ToolDefinition> DEFINITIONS = List.of(
            new ToolDefinition(CURRENT_DATE_TIME,
                    "Returns the current date and time in ISO 8601 with offset, in the server time zone",
                    ToolDefinition.emptyParameters(), false));

    private final Clock clock;
    private final ZoneId zone;

    public SystemToolExecutor(Clock clock, @Value("${agent.timezone:America/Sao_Paulo}") String timezone) {
        this.clock = clock;
        this.zone = ZoneId.of(timezone);
    }

    public List<ToolDefinition> definitions() {
        return DEFINITIONS;
    }

    public boolean isSystem(String name) {
        return DEFINITIONS.stream().anyMatch(t -> t.name().equals(name));
    }

    public String execute(String name, String argumentsJson) {
        if (CURRENT_DATE_TIME.equals(name)) {
            return ZonedDateTime.now(clock).withZoneSameInstant(zone)
                    .truncatedTo(ChronoUnit.SECONDS)
                    .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        }
        throw new IllegalArgumentException("Unknown system tool '" + name + "'");
    }
}
