package ai.agent.audit;

import ai.agent.runs.RunStore;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

/**
 * Hands each call of a program to a conversation route to the {@link ApiCallRecorder} once it has been answered
 * (after a stream too): method, the route's pattern with its variables named as in the API, status, time, thread,
 * run and key hash. Never the body or the query string. Calls of the playground screen, which its proxy marks with
 * {@code X-Agent-Client: playground}, and calls without a thread (the list of threads) are left out.
 */
@Component
public class ApiCallInterceptor implements HandlerInterceptor {

    public static final String CLIENT_HEADER = "X-Agent-Client";
    public static final String PLAYGROUND_CLIENT = "playground";
    private static final String STARTED = ApiCallInterceptor.class.getName() + ".started";

    private final ApiCallRecorder recorder;
    private final RunStore runs;
    private final Clock clock;

    public ApiCallInterceptor(ApiCallRecorder recorder, RunStore runs, Clock clock) {
        this.recorder = recorder;
        this.runs = runs;
        this.clock = clock;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(STARTED, clock.instant());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        try {
            String caller = AuditContext.caller();
            Instant started = (Instant) request.getAttribute(STARTED);
            if (caller == null || started == null || PLAYGROUND_CLIENT.equalsIgnoreCase(request.getHeader(CLIENT_HEADER))) {
                return;
            }
            Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            if (pattern == null) {
                return;
            }
            @SuppressWarnings("unchecked")
            Map<String, String> vars = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
            vars = vars == null ? Map.of() : vars;
            String thread = first(vars.get("threadId"), vars.get("conversationId"), ApiCallScope.thread());
            if (thread == null) {
                return;
            }
            String run = first(vars.get("runId"), ApiCallScope.run());
            String method = request.getMethod();
            String runStatus = "GET".equals(method) && vars.get("runId") != null
                    ? runs.find(run).map(r -> r.status().json()).orElse(null)
                    : null;
            long latency = Math.max(0, clock.instant().toEpochMilli() - started.toEpochMilli());
            int status = ex != null && response.getStatus() < 400 ? 500 : response.getStatus();
            recorder.record(new ApiCallRecorder.Call(started, method, route(pattern.toString()), status,
                    latency, thread, run, caller, runStatus));
        } catch (RuntimeException e) {
            // A lost call must not fail the client's request
        }
    }

    /** The pattern with the API's names for the variables: {@code /v1/threads/{thread_id}/runs/{run_id}}. */
    static String route(String pattern) {
        return pattern.replace("{threadId}", "{thread_id}").replace("{conversationId}", "{thread_id}")
                .replace("{runId}", "{run_id}").replace("{messageId}", "{message_id}");
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
