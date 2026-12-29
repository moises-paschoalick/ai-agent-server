package ai.agent.flows;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * {@link FlowProperties} checked and normalized: a bad value stops the startup with a message that names the
 * variable. Allowed hosts are exact host names or IPs, lower case: no wildcards and no ranges.
 */
public record FlowSettings(boolean enabled, Set<String> allowedHosts, Set<String> env, Duration executionRetention,
                           int maxConcurrent, Duration timeout, int maxSteps, long maxMsgBytes, long httpMaxBytes,
                           Duration httpTimeout, Duration postgresStatementTimeout, int postgresMaxRows,
                           int memoryExecutions) {

    static final String ALLOWED_HOSTS = "AGENT_FLOWS_ALLOWED_HOSTS";
    private static final Pattern HOST = Pattern.compile("[a-z0-9]([a-z0-9.-]*[a-z0-9])?|\\[?[0-9a-f:.]+]?");
    private static final Pattern ENV_NAME = Pattern.compile("[A-Z_][A-Z0-9_]*");

    /** Defaults, for tests. */
    public static FlowSettings defaults() {
        return new FlowSettings(true, Set.of(), Set.of(), Duration.ofDays(30), 20, Duration.ofSeconds(30), 200,
                1024 * 1024, 1024 * 1024, Duration.ofSeconds(10), Duration.ofSeconds(5), 1000, 500);
    }

    public static FlowSettings of(FlowProperties p) {
        Set<String> hosts = hosts(p.allowedHosts(), ALLOWED_HOSTS);
        Set<String> env = Set.copyOf(clean(p.env()));
        for (String name : env) {
            if (!ENV_NAME.matcher(name).matches()) {
                throw new IllegalStateException("AGENT_FLOWS_ENV: '" + name + "' is not a variable name");
            }
        }
        return new FlowSettings(p.enabled(), hosts, env,
                positive(p.executionRetention(), "AGENT_FLOWS_EXECUTION_RETENTION"),
                positive(p.maxConcurrent(), "AGENT_FLOWS_MAX_CONCURRENT"),
                positive(p.timeout(), "AGENT_FLOWS_TIMEOUT"),
                positive(p.maxSteps(), "AGENT_FLOWS_MAX_STEPS"),
                positive(p.maxMsgBytes().toBytes(), "AGENT_FLOWS_MAX_MSG_BYTES"),
                positive(p.httpMaxBytes().toBytes(), "AGENT_FLOWS_HTTP_MAX_BYTES"),
                positive(p.httpTimeout(), "AGENT_FLOWS_HTTP_TIMEOUT"),
                positive(p.postgresStatementTimeout(), "AGENT_FLOWS_POSTGRES_STATEMENT_TIMEOUT"),
                positive(p.postgresMaxRows(), "AGENT_FLOWS_POSTGRES_MAX_ROWS"),
                positive(p.memoryExecutions(), "AGENT_FLOWS_MEMORY_EXECUTIONS"));
    }

    /** The hosts of {@code variable}, lower case; anything but a host name or IP stops the startup. */
    public static Set<String> hosts(List<String> values, String variable) {
        Set<String> hosts = clean(values).stream().map(h -> h.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
        for (String host : hosts) {
            if (host.contains("*") || host.contains("/") || !HOST.matcher(host).matches()) {
                throw new IllegalStateException(variable + ": '" + host
                        + "' is not a host name or IP; use exact names, comma-separated, without wildcards or ranges");
            }
        }
        return hosts;
    }

    public boolean allowsHost(String host) {
        return host != null && allowedHosts.contains(host.toLowerCase(Locale.ROOT));
    }

    private static List<String> clean(List<String> values) {
        return values == null ? List.of() : values.stream().map(String::strip).filter(v -> !v.isEmpty()).toList();
    }

    private static Duration positive(Duration value, String variable) {
        if (value == null || value.isNegative() || value.isZero()) {
            throw new IllegalStateException(variable + " must be greater than zero, got '" + value + "'");
        }
        return value;
    }

    private static int positive(int value, String variable) {
        if (value <= 0) {
            throw new IllegalStateException(variable + " must be greater than zero, got " + value);
        }
        return value;
    }

    private static long positive(long value, String variable) {
        if (value <= 0) {
            throw new IllegalStateException(variable + " must be greater than zero, got " + value);
        }
        return value;
    }
}
