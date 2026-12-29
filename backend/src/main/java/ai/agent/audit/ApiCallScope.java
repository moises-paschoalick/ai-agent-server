package ai.agent.audit;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * The thread and the run that the current HTTP request created or used, when the route does not name them (a
 * {@code POST /threads}, the body of {@code /chat}, a new run): the services tell it here, and the recorder of
 * the program's calls reads it when the request ends. Outside an HTTP request (the run worker, a channel) it does
 * nothing.
 */
public final class ApiCallScope {

    static final String THREAD = ApiCallScope.class.getName() + ".thread";
    static final String RUN = ApiCallScope.class.getName() + ".run";

    private ApiCallScope() {}

    public static void thread(String threadId) {
        set(THREAD, threadId);
    }

    public static void run(String threadId, String runId) {
        set(THREAD, threadId);
        set(RUN, runId);
    }

    /** The thread told in this request, or null. */
    public static String thread() {
        return get(THREAD);
    }

    /** The run told in this request, or null. */
    public static String run() {
        return get(RUN);
    }

    private static void set(String name, String value) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null && value != null) {
            attributes.setAttribute(name, value, RequestAttributes.SCOPE_REQUEST);
        }
    }

    private static String get(String name) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        return attributes == null ? null : (String) attributes.getAttribute(name, RequestAttributes.SCOPE_REQUEST);
    }
}
