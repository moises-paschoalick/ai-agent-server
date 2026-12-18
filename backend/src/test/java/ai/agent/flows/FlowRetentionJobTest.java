package ai.agent.flows;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static ai.agent.flows.TestFlows.execution;
import static org.assertj.core.api.Assertions.assertThat;

class FlowRetentionJobTest {

    @Test
    void olderThanTheRetentionGoAway() {
        Instant now = Instant.parse("2026-12-14T04:15:00Z");
        InMemoryFlowExecutionStore store = new InMemoryFlowExecutionStore(10);
        store.save(execution("old", "flow_1", null, FlowExecution.Status.SUCCESS, now.minusSeconds(31L * 24 * 3600).getEpochSecond()));
        store.save(execution("recent", "flow_1", null, FlowExecution.Status.SUCCESS, now.minusSeconds(29L * 24 * 3600).getEpochSecond()));

        int deleted = new FlowRetentionJob(store, FlowSettings.defaults(), Clock.fixed(now, ZoneOffset.UTC)).purge();

        assertThat(deleted).isEqualTo(1);
        assertThat(store.list("flow_1", false, 10)).extracting(FlowExecution::id).containsExactly("recent");
    }
}
