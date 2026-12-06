package ai.agent.channels;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;

/** Once a day, deletes the channel messages finished before the retention period. Threads are kept. */
@Slf4j
@Component
public class ChannelRetentionJob {

    private final ChannelStore store;
    private final Clock clock;
    private final Duration retention;

    public ChannelRetentionJob(ChannelStore store, Clock clock, @Value("${agent.channels.retention:30d}") Duration retention) {
        if (retention.isNegative() || retention.isZero()) {
            throw new IllegalStateException("AGENT_CHANNELS_RETENTION must be positive (got " + retention + ").");
        }
        this.store = store;
        this.clock = clock;
        this.retention = retention;
    }

    @Scheduled(cron = "${agent.channels.retention-cron:0 45 3 * * *}")
    public int purge() {
        int deleted = store.deleteFinishedBefore(clock.instant().minus(retention).getEpochSecond());
        if (deleted > 0) {
            log.info("Deleted {} channel message(s) older than {}", deleted, retention);
        }
        return deleted;
    }
}
