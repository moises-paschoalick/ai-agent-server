package ai.agent.audit;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ApiCallRecorderTest {

    private static final String RUN_ROUTE = "/v1/threads/{thread_id}/runs/{run_id}";
    private static final String SUBMIT = RUN_ROUTE + "/submit_tool_outputs";

    /** A clock moved by the test. */
    private static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-23T10:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }
    }

    private final TestClock clock = new TestClock();
    private final InMemoryAuditLog audit = new InMemoryAuditLog();
    private final ApiCallRecorder recorder = new ApiCallRecorder(audit, clock);

    private ApiCallRecorder.Call call(String method, String route, String caller, String runStatus) {
        return new ApiCallRecorder.Call(clock.instant(), method, route, 200, 5, "thread_a", "run_a", caller, runStatus);
    }

    private List<AuditEvent> events() {
        return audit.query(new AuditQuery(null, null, null, AuditEvent.API_CALL, null, 500)).reversed();
    }

    @Test
    void fourteenReadsOfTheRunBecomeOneEventWrittenBeforeTheToolOutputs() {
        Instant first = clock.instant();
        for (int i = 0; i < 14; i++) {
            recorder.record(call("GET", RUN_ROUTE, "key_a", i < 13 ? "in_progress" : "requires_action"));
            clock.advance(Duration.ofMillis(500));
        }
        assertThat(events()).isEmpty();

        recorder.record(call("POST", SUBMIT, "key_a", null));

        List<AuditEvent> events = events();
        assertThat(events).hasSize(2);
        AuditEvent group = events.get(0);
        assertThat(group.at()).isEqualTo(first);
        assertThat(group.detail()).containsEntry("route", RUN_ROUTE).containsEntry("count", 14)
                .containsEntry("run_status", "requires_action")
                .containsEntry("last_at", first.plus(Duration.ofMillis(6_500)).toString());
        assertThat(group.apiKeyHash()).isEqualTo("key_a");
        assertThat(events.get(1).detail()).containsEntry("route", SUBMIT).doesNotContainKey("count");
    }

    @Test
    void anIdleGroupIsWrittenByTheCleanupAndABusyOneIsNot() {
        recorder.record(call("GET", RUN_ROUTE, "key_a", "in_progress"));
        clock.advance(Duration.ofSeconds(9));
        recorder.flushIdle();
        assertThat(events()).isEmpty();

        clock.advance(Duration.ofSeconds(1));
        recorder.flushIdle();
        assertThat(events()).hasSize(1);
        assertThat(events().get(0).detail()).doesNotContainKey("count").containsEntry("run_status", "in_progress");
    }

    @Test
    void anotherKeyOnTheThreadDoesNotCloseTheGroup() {
        recorder.record(call("GET", RUN_ROUTE, "key_a", "in_progress"));
        recorder.record(call("POST", SUBMIT, "key_b", null));
        recorder.record(call("GET", RUN_ROUTE, "key_a", "in_progress"));
        assertThat(events()).hasSize(1);

        recorder.flushAll();
        assertThat(events()).hasSize(2);
        assertThat(events().get(1).detail()).containsEntry("count", 2);
    }

    @Test
    void aReadOfAnotherRouteClosesTheGroupAndOpensItsOwn() {
        recorder.record(call("GET", RUN_ROUTE, "key_a", "completed"));
        recorder.record(call("GET", "/v1/threads/{thread_id}/messages", "key_a", null));
        assertThat(events()).hasSize(1);
        recorder.flushAll();
        assertThat(events()).extracting(e -> e.detail().get("route"))
                .containsExactly(RUN_ROUTE, "/v1/threads/{thread_id}/messages");
    }
}
