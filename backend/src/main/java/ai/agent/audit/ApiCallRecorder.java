package ai.agent.audit;

import jakarta.annotation.PreDestroy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;

/**
 * Records a program's calls to the conversation routes as {@code api_call} events. Reads in a row of the same
 * route, thread, run and key (a client polling a run) become one event, with how many there were, the last time
 * and the last run status read; the group is written when the same key makes another call on the thread, after
 * {@link #IDLE} without a new read, or when the server stops. A group's event keeps the time of its first read.
 */
@Component
public class ApiCallRecorder {

    public static final Duration IDLE = Duration.ofSeconds(10);

    /** One call: never the body, the query string or the key, only these. */
    public record Call(Instant at, String method, String route, int status, long latencyMs, String threadId,
                       String runId, String caller, String runStatus) {

        boolean isRead() {
            return "GET".equals(method);
        }

        boolean sameGroup(Call other) {
            return route.equals(other.route) && Objects.equals(runId, other.runId);
        }
    }

    private static final class Group {
        final Call first;
        Call last;
        int count = 1;
        Instant lastSeen;

        Group(Call call, Instant seen) {
            first = call;
            last = call;
            lastSeen = seen;
        }
    }

    private record Scope(String caller, String threadId) {}

    private final AuditLog audit;
    private final Clock clock;
    /** The open group of each key on each thread: a call of the same key on the thread closes it. */
    private final Map<Scope, Group> open = new HashMap<>();

    public ApiCallRecorder(AuditLog audit, Clock clock) {
        this.audit = audit;
        this.clock = clock;
    }

    public synchronized void record(Call call) {
        Scope scope = new Scope(call.caller(), call.threadId());
        Group group = open.get(scope);
        if (group != null && call.isRead() && group.first.sameGroup(call)) {
            group.count++;
            group.last = call;
            group.lastSeen = clock.instant();
            return;
        }
        if (group != null) {
            open.remove(scope);
            write(group);
        }
        if (call.isRead()) {
            open.put(scope, new Group(call, clock.instant()));
        } else {
            audit.record(event(call, call.at(), 1, null));
        }
    }

    /** Writes the groups without a read for {@link #IDLE}. */
    @Scheduled(fixedDelay = 2_000)
    public synchronized void flushIdle() {
        Instant limit = clock.instant().minus(IDLE);
        for (Iterator<Group> it = open.values().iterator(); it.hasNext(); ) {
            Group group = it.next();
            if (!group.lastSeen.isAfter(limit)) {
                it.remove();
                write(group);
            }
        }
    }

    @PreDestroy
    public synchronized void flushAll() {
        open.values().forEach(this::write);
        open.clear();
    }

    private void write(Group group) {
        audit.record(event(group.last, group.first.at(), group.count, group.count > 1 ? group.last.at() : null));
    }

    private static AuditEvent event(Call call, Instant at, int count, Instant lastAt) {
        Map<String, Object> detail = new HashMap<>();
        detail.put("method", call.method());
        detail.put("route", call.route());
        detail.put("status", call.status());
        if (count > 1) {
            detail.put("count", count);
            detail.put("last_at", lastAt.toString());
        }
        if (call.runStatus() != null) {
            detail.put("run_status", call.runStatus());
        }
        return new AuditEvent(null, at, AuditEvent.API_CALL, call.threadId(), call.runId(), null, call.caller(),
                null, call.latencyMs(), null, null, null, null, null, String.valueOf(call.status()), null, detail);
    }
}
