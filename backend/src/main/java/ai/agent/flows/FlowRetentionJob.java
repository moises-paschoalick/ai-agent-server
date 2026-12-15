package ai.agent.flows;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;

/** Once a day, deletes the flow executions older than AGENT_FLOWS_EXECUTION_RETENTION (30 days). */
@Slf4j
public class FlowRetentionJob {

    private final FlowExecutionStore executions;
    private final FlowSettings settings;
    private final Clock clock;

    public FlowRetentionJob(FlowExecutionStore executions, FlowSettings settings, Clock clock) {
        this.executions = executions;
        this.settings = settings;
        this.clock = clock;
    }

    @Scheduled(cron = "${agent.flows.retention-cron:0 15 4 * * *}")
    public int purge() {
        int deleted = executions.deleteStartedBefore(clock.instant().minus(settings.executionRetention()).getEpochSecond());
        if (deleted > 0) {
            log.info("Deleted {} flow execution(s) older than {}", deleted, settings.executionRetention());
        }
        return deleted;
    }
}
