package ai.agent.flows;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

import java.time.Duration;
import java.util.List;

/** Tool flows ({@code agent.flows.*}), checked at startup by {@link FlowSettings#of}. */
@ConfigurationProperties(prefix = "agent.flows")
public record FlowProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("") List<String> allowedHosts,
        @DefaultValue("") List<String> env,
        @DefaultValue("30d") Duration executionRetention,
        @DefaultValue("0 15 4 * * *") String retentionCron,
        @DefaultValue("20") int maxConcurrent,
        @DefaultValue("30s") Duration timeout,
        @DefaultValue("200") int maxSteps,
        @DefaultValue("1MB") DataSize maxMsgBytes,
        @DefaultValue("1MB") DataSize httpMaxBytes,
        @DefaultValue("10s") Duration httpTimeout,
        @DefaultValue("5s") Duration postgresStatementTimeout,
        @DefaultValue("1000") int postgresMaxRows,
        @DefaultValue("500") int memoryExecutions) {
}
