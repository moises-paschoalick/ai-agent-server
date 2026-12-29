package ai.agent.controller;

import ai.agent.api.v1.dto.ListResponse;
import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditQuery;
import ai.agent.errors.NotFoundException;
import ai.agent.runs.Run;
import ai.agent.runs.RunStore;
import ai.agent.security.ApiKeys;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The runs that came from programs, through POST /chat with a client's key or through /v1 with any key, newest first,
 * for the API item of the Channels screen. Each one says its entry and the hash of the key that created it.
 */
@RestController
public class ApiRunsController {

    private final RunItems items;
    private final ApiKeys keys;
    private final RunStore runs;
    private final AuditLog audit;

    public ApiRunsController(RunItems items, ApiKeys keys, RunStore runs, AuditLog audit) {
        this.items = items;
        this.keys = keys;
        this.runs = runs;
        this.audit = audit;
    }

    /** A playground item plus where the run came in and which key sent it. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Item(@JsonUnwrapped RunItems.Item run, String entry, String caller, boolean playgroundKey) {}

    @GetMapping("/api-runs")
    public ListResponse<Item> runs(@RequestParam(name = "assistant_id", required = false) String assistantId,
                                   @RequestParam(required = false) String caller,
                                   @RequestParam(required = false) Integer limit,
                                   @RequestParam(required = false) String before) {
        return items.page(Run.ORIGIN_API, assistantId, caller, limit, before,
                (run, item) -> new Item(item, run.entry(), run.caller(), keys.isPlaygroundCaller(run.caller())));
    }

    /** One call of the program, or a group of reads in a row ({@code count}, {@code last_at}). */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Call(Instant at, String method, String route, Integer status, Long latencyMs, Integer count,
                       String lastAt, String runStatus) {

        static Call of(AuditEvent event) {
            var d = event.detail();
            return new Call(event.at(), (String) d.get("method"), (String) d.get("route"), number(d.get("status")),
                    event.latencyMs(), d.containsKey("count") ? number(d.get("count")) : 1,
                    (String) d.get("last_at"), (String) d.get("run_status"));
        }

        private static Integer number(Object value) {
            return value instanceof Number n ? n.intValue() : null;
        }
    }

    /**
     * The calls of an API run, oldest first: those of the run; those of its thread without a run from the end of the
     * previous run of the thread (or the start) until this one was created (the thread, the messages added), less the
     * reads that open that gap, which belong to the previous run; and the reads without a run right after this run
     * (reading the answer), until the next call that is not a read or the next run.
     */
    @GetMapping("/api-runs/{runId}/calls")
    public ListResponse<Call> calls(@PathVariable String runId) {
        List<Call> data = callEvents(apiRun(runId)).stream().map(Call::of).toList();
        String first = data.isEmpty() ? null : String.valueOf(data.getFirst().at());
        String last = data.isEmpty() ? null : String.valueOf(data.getLast().at());
        return new ListResponse<>("list", data, first, last, false);
    }

    /**
     * What the server did in a run: a call to the model ({@code kind} model) or a tool ({@code kind} tool). {@code start}
     * is when it began; a client tool lasts until the program sent its result, and is {@code waiting} until then.
     */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ServerItem(String kind, Instant start, Long latencyMs, Long ttftMs, String model, Integer promptTokens,
                             Integer completionTokens, String outcome, String name, String toolKind, Boolean waiting) {}

    /** The calls of the program and what the server did in an API run, on one axis: {@code start} to {@code end}. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Timeline(String object, String runId, Instant start, Instant end, List<Call> calls, List<ServerItem> server) {}

    /** Kinds of tool that the program runs: the run waits for its result. */
    private static final java.util.Set<String> CLIENT_KINDS = java.util.Set.of("client", "unknown");

    @GetMapping("/api-runs/{runId}/timeline")
    public Timeline timeline(@PathVariable String runId) {
        Run run = apiRun(runId);
        List<AuditEvent> calls = callEvents(run);
        List<AuditEvent> sends = calls.stream().filter(ApiRunsController::sendsResults).toList();
        List<ServerItem> server = new ArrayList<>();
        for (AuditEvent e : runEvents(run, AuditEvent.LLM_CALL)) {
            server.add(new ServerItem("model", begin(e), e.latencyMs(), e.ttftMs(), e.model(), e.promptTokens(),
                    e.completionTokens(), e.outcome(), null, null, null));
        }
        for (AuditEvent e : runEvents(run, AuditEvent.TOOL_CALL)) {
            if (CLIENT_KINDS.contains(e.outcome())) {
                Instant sent = sends.stream().map(AuditEvent::at).filter(at -> !at.isBefore(e.at())).findFirst().orElse(null);
                server.add(new ServerItem("tool", e.at(), sent == null ? null : sent.toEpochMilli() - e.at().toEpochMilli(),
                        null, null, null, null, null, e.toolName(), e.outcome(), sent == null));
            } else {
                server.add(new ServerItem("tool", begin(e), e.latencyMs(), null, null, null, null, null, e.toolName(),
                        e.outcome(), false));
            }
        }
        server.sort(Comparator.comparing(ServerItem::start));
        Instant start = null;
        Instant end = null;
        for (AuditEvent e : calls) {
            start = min(start, e.at());
            end = max(end, callEnd(e));
        }
        for (ServerItem i : server) {
            start = min(start, i.start());
            end = max(end, i.latencyMs() == null ? i.start() : i.start().plusMillis(i.latencyMs()));
        }
        return new Timeline("api_run.timeline", run.id(), start, end, calls.stream().map(Call::of).toList(), server);
    }

    private Run apiRun(String runId) {
        return runs.find(runId).filter(r -> Run.ORIGIN_API.equals(r.origin()))
                .orElseThrow(() -> new NotFoundException("No api run found with id '" + runId + "'."));
    }

    /** The api_call events of {@code run}, oldest first, as {@link #window} picks them. */
    private List<AuditEvent> callEvents(Run run) {
        List<AuditEvent> events = audit.query(new AuditQuery(run.threadId(), null, null, AuditEvent.API_CALL, null,
                AuditQuery.MAX_LIMIT)).stream().sorted(Comparator.comparing(AuditEvent::at)).toList();
        List<Run> thread = runs.forThread(run.threadId()).stream() // created_at is in seconds: then by the calls
                .sorted(Comparator.comparingLong(Run::createdAt)
                        .thenComparingInt(r -> first(events, r.id(), Instant.MAX)).thenComparing(Run::id))
                .toList();
        int index = thread.stream().map(Run::id).toList().indexOf(run.id());
        Run previous = index > 0 ? thread.get(index - 1) : null;
        Run next = index >= 0 && index < thread.size() - 1 ? thread.get(index + 1) : null;
        return window(events, run, previous, next);
    }

    /** The events of {@code type} of the run, oldest first. */
    private List<AuditEvent> runEvents(Run run, String type) {
        return audit.query(new AuditQuery(run.threadId(), run.id(), null, type, null, AuditQuery.MAX_LIMIT)).stream()
                .sorted(Comparator.comparing(AuditEvent::at)).toList();
    }

    /** A call that sends the result of client tools: submit_tool_outputs or /tools/result. */
    private static boolean sendsResults(AuditEvent call) {
        Object route = call.detail().get("route");
        return route instanceof String r && (r.endsWith("/submit_tool_outputs") || r.equals("/tools/result"));
    }

    /** When an event recorded at its end began. */
    private static Instant begin(AuditEvent event) {
        return event.latencyMs() == null ? event.at() : event.at().minusMillis(event.latencyMs());
    }

    /** When a call ended: a group at its last read plus the latency. */
    private static Instant callEnd(AuditEvent call) {
        Object last = call.detail().get("last_at");
        Instant from = last instanceof String l ? Instant.parse(l) : call.at();
        return call.latencyMs() == null ? from : from.plusMillis(call.latencyMs());
    }

    private static Instant min(Instant a, Instant b) {
        return a == null || b.isBefore(a) ? b : a;
    }

    private static Instant max(Instant a, Instant b) {
        return a == null || b.isAfter(a) ? b : a;
    }

    /**
     * {@code events} oldest first: the run's and those without a run while it went; those without a run between the
     * previous run and this one, less the leading reads; and the leading reads without a run between this run and the
     * next one.
     */
    static List<AuditEvent> window(List<AuditEvent> events, Run run, Run previous, Run next) {
        int first = first(events, run.id(), Instant.ofEpochSecond(run.createdAt() + 1));
        int last = Math.max(first - 1, last(events, run.id()));
        int from = previous == null ? 0 : last(events, previous.id()) + 1;
        if (previous != null && from == 0) { // the previous run left no calls: from its creation
            from = first(events, previous.id(), Instant.ofEpochSecond(previous.createdAt()));
        }
        int until = next == null ? events.size() : first(events, next.id(), Instant.ofEpochSecond(next.createdAt()));
        List<AuditEvent> kept = new ArrayList<>();
        boolean leading = previous != null;
        for (int i = from; i < first; i++) {
            AuditEvent e = events.get(i);
            if (e.runId() != null) continue;
            if (leading && read(e)) continue;
            leading = false;
            kept.add(e);
        }
        for (int i = first; i <= last; i++) {
            AuditEvent e = events.get(i);
            if (e.runId() == null || run.id().equals(e.runId())) kept.add(e);
        }
        for (int i = last + 1; i < Math.max(until, last + 1); i++) {
            AuditEvent e = events.get(i);
            if (e.runId() != null) continue;
            if (!read(e)) break;
            kept.add(e);
        }
        return kept;
    }

    /** The index of the first call of {@code runId}, else of the first call at or after {@code fallback}. */
    private static int first(List<AuditEvent> events, String runId, Instant fallback) {
        for (int i = 0; i < events.size(); i++) {
            if (runId.equals(events.get(i).runId())) return i;
        }
        for (int i = 0; i < events.size(); i++) {
            if (!events.get(i).at().isBefore(fallback)) return i;
        }
        return events.size();
    }

    /** The index of the last call of {@code runId}, else -1. */
    private static int last(List<AuditEvent> events, String runId) {
        for (int i = events.size() - 1; i >= 0; i--) {
            if (runId.equals(events.get(i).runId())) return i;
        }
        return -1;
    }

    private static boolean read(AuditEvent event) {
        return "GET".equals(event.detail().get("method"));
    }
}
