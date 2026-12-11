package ai.agent.costs;

import ai.agent.audit.AuditLog;
import ai.agent.audit.CostQuery;
import ai.agent.audit.CostReport;
import ai.agent.errors.ValidationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;

/**
 * GET /usage/costs: what the model calls cost in a period (by default the last 30 days, or the whole thread
 * with {@code thread_id}), from the audit trail, priced when each call was made.
 */
@RestController
public class UsageCostsController {

    static final Duration DEFAULT_PERIOD = Duration.ofDays(30);

    private final AuditLog audit;
    private final String store;
    private final Clock clock;

    @Autowired
    public UsageCostsController(AuditLog audit, @Value("${agent.store.type:memory}") String store) {
        this(audit, store, Clock.systemUTC());
    }

    UsageCostsController(AuditLog audit, String store, Clock clock) {
        this.audit = audit;
        this.store = "postgres".equalsIgnoreCase(store.strip()) ? "postgres" : "memory";
        this.clock = clock;
    }

    @GetMapping("/usage/costs")
    public CostReport costs(@RequestParam(required = false) String since,
                            @RequestParam(required = false) String until,
                            @RequestParam(name = "thread_id", required = false) String threadId) {
        String thread = threadId == null || threadId.isBlank() ? null : threadId.strip();
        Instant from = parse(since, "since");
        Instant to = parse(until, "until");
        if (from == null && thread == null) {
            from = (to != null ? to : clock.instant()).minus(DEFAULT_PERIOD);
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new ValidationException("since must not be after until", "since");
        }
        return audit.costs(new CostQuery(from, to, thread)).withStore(store);
    }

    private static Instant parse(String value, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw new ValidationException(field + " must be an ISO-8601 instant, like 2026-11-01T12:00:00Z", field);
        }
    }
}
