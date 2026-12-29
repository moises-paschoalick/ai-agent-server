package ai.agent.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** What every {@link AuditLog} does, whatever the storage. */
public abstract class AuditLogContract {

    protected AuditLog audit;

    /** An empty log. */
    protected abstract AuditLog fresh();

    @BeforeEach
    void open() {
        audit = fresh();
    }

    private static final Instant T0 = Instant.parse("2026-11-01T12:00:00Z");

    private static AuditEvent call(String thread, String run, int secondsAfter) {
        return AuditEvent.of(AuditEvent.LLM_CALL).withAt(T0.plusSeconds(secondsAfter)).withScope(thread, run, "asst_1")
                .withCall("stub:stub-model", 120L, 10, 5, 15).withOutcome("message", null)
                .withCost(new BigDecimal("0.0000350000"), new BigDecimal("0.0000150000"), new BigDecimal("0.0000200000"));
    }

    private static AuditQuery all() {
        return new AuditQuery(null, null, null, null, null, AuditQuery.MAX_LIMIT);
    }

    @Test
    void everyFieldRoundTripsNewestFirst() {
        AuditEvent first = call("thread_a", null, 0);
        AuditEvent second = AuditEvent.of(AuditEvent.TOOL_CALL).withAt(T0.plusSeconds(1)).withScope("thread_a", "run_1", "asst_1")
                .withTool("calculate", 3L).withOutcome("system", null).withDetail(Map.of("k", "v"));
        audit.record(first);
        audit.record(second);

        List<AuditEvent> events = audit.query(all());
        assertThat(events).hasSize(2);
        assertThat(events.get(0)).usingRecursiveComparison().ignoringFields("id").isEqualTo(second);
        assertThat(events.get(1)).usingRecursiveComparison().ignoringFields("id").isEqualTo(first);
        assertThat(events.get(0).id()).isGreaterThan(events.get(1).id());
    }

    @Test
    void filtersCombineAndLimitCuts() {
        audit.record(call("thread_a", null, 0));
        audit.record(call("thread_a", "run_1", 1));
        audit.record(call("thread_b", null, 2));
        audit.record(AuditEvent.of(AuditEvent.THREAD_DELETED).withAt(T0.plusSeconds(3)).withScope("thread_a", null, null));

        assertThat(audit.query(new AuditQuery("thread_a", null, null, null, null, 50))).hasSize(3);
        assertThat(audit.query(new AuditQuery("thread_a", null, null, AuditEvent.LLM_CALL, null, 50))).hasSize(2);
        assertThat(audit.query(new AuditQuery(null, "run_1", null, null, null, 50))).hasSize(1);
        assertThat(audit.query(new AuditQuery(null, null, "asst_1", null, null, 50))).hasSize(3);
        assertThat(audit.query(new AuditQuery(null, null, null, null, T0.plusSeconds(2), 50)))
                .extracting(AuditEvent::type).containsExactly(AuditEvent.THREAD_DELETED, AuditEvent.LLM_CALL);
        assertThat(audit.query(new AuditQuery(null, null, null, null, null, 1)))
                .extracting(AuditEvent::type).containsExactly(AuditEvent.THREAD_DELETED);
    }

    @Test
    void deleteOlderThanRemovesOnlyOldEvents() {
        audit.record(call("thread_a", null, 0));
        audit.record(call("thread_a", null, 100));

        assertThat(audit.deleteOlderThan(T0.plusSeconds(50))).isEqualTo(1);
        assertThat(audit.query(all())).extracting(AuditEvent::at).containsExactly(T0.plusSeconds(100));
    }

    private static AuditEvent priced(String thread, String assistant, String model, int secondsAfter, String cost,
                                     int prompt, int completion) {
        AuditEvent event = AuditEvent.of(AuditEvent.LLM_CALL).withAt(T0.plusSeconds(secondsAfter))
                .withScope(thread, null, assistant).withCall(model, 100L, prompt, completion, prompt + completion)
                .withOutcome("message", null);
        if (cost == null) {
            return event;
        }
        BigDecimal total = new BigDecimal(cost);
        BigDecimal half = total.divide(BigDecimal.TWO);
        return event.withCost(total, half, total.subtract(half));
    }

    @Test
    void costsSumPricedCallsAndCountUnpricedOnes() {
        audit.record(priced("thread_a", "asst_1", "openrouter:a/cheap", 0, "0.001", 1000, 200));
        audit.record(priced("thread_a", "asst_1", "openrouter:b/dear", 1, "0.002", 500, 100));
        audit.record(priced("thread_b", null, "anthropic:unpriced", 2, null, 300, 30));
        audit.record(AuditEvent.of(AuditEvent.LLM_CALL).withAt(T0.plusSeconds(3)).withScope("thread_a", null, "asst_1")
                .withCall("openrouter:a/cheap", 10L, null, null, null).withOutcome("error", "timeout"));
        audit.record(AuditEvent.of(AuditEvent.TOOL_CALL).withAt(T0.plusSeconds(4)).withScope("thread_a", null, null));

        CostReport report = audit.costs(new CostQuery(null, null, null));

        assertThat(report.total().costUsd()).isEqualByComparingTo("0.003");
        assertThat(report.total().calls()).isEqualTo(3);
        assertThat(report.total().unpricedCalls()).isEqualTo(1);
        assertThat(report.total().promptTokens()).isEqualTo(1800);
        assertThat(report.total().inputCostUsd().add(report.total().outputCostUsd())).isEqualByComparingTo("0.003");
        // 0.003 for the 1800 tokens with a price
        assertThat(report.total().costPerMillionTokens()).isEqualByComparingTo("1.666667");
        assertThat(report.byModel()).extracting(CostReport.Group::id)
                .containsExactly("openrouter:b/dear", "openrouter:a/cheap", "anthropic:unpriced");
        assertThat(report.byThread()).extracting(CostReport.Group::id).containsExactly("thread_a", "thread_b");
        assertThat(report.byThread().getFirst().costUsd()).isEqualByComparingTo("0.003");
        assertThat(report.byAssistant()).extracting(CostReport.Group::id).containsExactly("asst_1", null);
        assertThat(report.byAssistant().get(1).costPerMillionTokens()).isNull();
    }

    @Test
    void costsFilterByThreadAndPeriod() {
        audit.record(priced("thread_a", "asst_1", "m:a", 0, "0.001", 10, 10));
        audit.record(priced("thread_a", "asst_1", "m:a", 10, "0.002", 10, 10));
        audit.record(priced("thread_b", "asst_1", "m:a", 20, "0.004", 10, 10));

        assertThat(audit.costs(new CostQuery(null, null, "thread_a")).total().costUsd()).isEqualByComparingTo("0.003");
        assertThat(audit.costs(new CostQuery(T0.plusSeconds(10), T0.plusSeconds(20), null)).total().costUsd())
                .isEqualByComparingTo("0.002");
        assertThat(audit.costs(new CostQuery(T0.plusSeconds(30), null, null)).total().calls()).isZero();
        assertThat(audit.costs(new CostQuery(T0.plusSeconds(30), null, null)).total().costUsd()).isEqualByComparingTo("0");
    }

    @Test
    void costsIncludeTheEmbeddingCallsThatWorked() {
        audit.record(priced("thread_a", "asst_1", "m:a", 0, "0.001", 10, 10));
        audit.record(AuditEvent.of(AuditEvent.EMBEDDING_CALL).withAt(T0).withCall("openai:text-embedding-3-small", 5L, 10_000, 0, 10_000)
                .withOutcome("success", null).withCost(new BigDecimal("0.0002"), new BigDecimal("0.0002"), BigDecimal.ZERO));
        audit.record(AuditEvent.of(AuditEvent.EMBEDDING_CALL).withAt(T0).withCall("openai:text-embedding-3-small", 5L, null, null, null)
                .withOutcome("error", "timeout"));

        CostReport report = audit.costs(new CostQuery(null, null, null));

        assertThat(report.total().calls()).isEqualTo(2);
        assertThat(report.total().costUsd()).isEqualByComparingTo("0.0012");
        assertThat(report.byModel()).extracting(CostReport.Group::id).containsExactly("m:a", "openai:text-embedding-3-small");
        assertThat(report.byModel().get(1).promptTokens()).isEqualTo(10_000);
        assertThat(report.embeddings().byOperation()).extracting(CostReport.Group::id).containsExactly("other");
    }

    private static AuditEvent embedding(String thread, String operation, int tokens, String cost) {
        AuditEvent event = AuditEvent.of(AuditEvent.EMBEDDING_CALL).withAt(T0).withScope(thread, null, null)
                .withCall("openai:text-embedding-3-small", 5L, tokens, 0, tokens).withOutcome("success", null)
                .withDetail(Map.of("operation", operation));
        return cost == null ? event : event.withCost(new BigDecimal(cost), new BigDecimal(cost), BigDecimal.ZERO);
    }

    @Test
    void costsOfTheEmbeddingsAloneByWhatTheyWereFor() {
        audit.record(priced("thread_a", "asst_1", "m:a", 0, "0.001", 10, 10));
        audit.record(embedding(null, "index", 10_000, "0.0002"));
        audit.record(embedding(null, "index", 5_000, "0.0001"));
        audit.record(embedding("thread_a", "search", 20, "0.0000004"));
        audit.record(embedding(null, "search", 30, null));

        CostReport.Embeddings embeddings = audit.costs(new CostQuery(null, null, null)).embeddings();

        assertThat(embeddings.total().costUsd()).isEqualByComparingTo("0.0003004");
        assertThat(embeddings.total().promptTokens()).isEqualTo(15_050);
        assertThat(embeddings.byOperation()).extracting(CostReport.Group::id).containsExactly("index", "search");
        assertThat(embeddings.byOperation()).extracting(CostReport.Group::calls).containsExactly(2L, 2L);
        assertThat(embeddings.byOperation().get(1).unpricedCalls()).isEqualTo(1);
        assertThat(audit.costs(new CostQuery(null, null, "thread_a")).embeddings().total().promptTokens()).isEqualTo(20);
    }

    @Test
    void withoutEmbeddingsTheirCostIsZero() {
        audit.record(priced("thread_a", "asst_1", "m:a", 0, "0.001", 10, 10));

        CostReport.Embeddings embeddings = audit.costs(new CostQuery(null, null, null)).embeddings();

        assertThat(embeddings.total().calls()).isZero();
        assertThat(embeddings.byOperation()).isEmpty();
    }
}
