package ai.agent.audit;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Costs of a period: the total and the same sums by model, thread and assistant, most expensive first. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record CostReport(Totals total,
                         @JsonProperty("by_model") List<Group> byModel,
                         @JsonProperty("by_thread") List<Group> byThread,
                         @JsonProperty("by_assistant") List<Group> byAssistant,
                         String store) {

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Totals(@JsonProperty("cost_usd") BigDecimal costUsd,
                         @JsonProperty("input_cost_usd") BigDecimal inputCostUsd,
                         @JsonProperty("output_cost_usd") BigDecimal outputCostUsd,
                         @JsonProperty("prompt_tokens") long promptTokens,
                         @JsonProperty("completion_tokens") long completionTokens,
                         long calls,
                         @JsonProperty("unpriced_calls") long unpricedCalls,
                         @JsonProperty("cost_per_million_tokens") BigDecimal costPerMillionTokens) {}

    /** {@code id}: the model, thread or assistant (null for calls without an assistant). */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Group(String id,
                        @JsonProperty("cost_usd") BigDecimal costUsd,
                        @JsonProperty("input_cost_usd") BigDecimal inputCostUsd,
                        @JsonProperty("output_cost_usd") BigDecimal outputCostUsd,
                        @JsonProperty("prompt_tokens") long promptTokens,
                        @JsonProperty("completion_tokens") long completionTokens,
                        long calls,
                        @JsonProperty("unpriced_calls") long unpricedCalls,
                        @JsonProperty("cost_per_million_tokens") BigDecimal costPerMillionTokens) {}

    public CostReport withStore(String value) {
        return new CostReport(total, byModel, byThread, byAssistant, value);
    }

    /** The report of the rows, which may repeat a model, thread or assistant. */
    public static CostReport from(List<CostRow> rows) {
        CostRow all = rows.stream().reduce(CostReport::plus).orElse(null);
        CostRow sum = all == null ? new CostRow(null, null, null, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, 0, 0, 0) : all;
        return new CostReport(
                new Totals(sum.cost(), sum.inputCost(), sum.outputCost(), sum.promptTokens(), sum.completionTokens(),
                        sum.calls(), sum.unpricedCalls(), perMillion(sum)),
                groups(rows, CostRow::model), groups(rows, CostRow::threadId), groups(rows, CostRow::assistantId), null);
    }

    private static List<Group> groups(List<CostRow> rows, Function<CostRow, String> key) {
        Map<String, CostRow> byKey = new LinkedHashMap<>();
        for (CostRow row : rows) {
            byKey.merge(String.valueOf(key.apply(row)), row, CostReport::plus);
        }
        return byKey.values().stream()
                .map(r -> new Group(key.apply(r), r.cost(), r.inputCost(), r.outputCost(), r.promptTokens(),
                        r.completionTokens(), r.calls(), r.unpricedCalls(), perMillion(r)))
                .sorted(Comparator.comparing(Group::costUsd).reversed().thenComparing(Group::calls, Comparator.reverseOrder()))
                .toList();
    }

    /** Keeps the model, thread and assistant of {@code a} where {@code b} agrees, else null. */
    private static CostRow plus(CostRow a, CostRow b) {
        return new CostRow(same(a.model(), b.model()), same(a.threadId(), b.threadId()),
                same(a.assistantId(), b.assistantId()), a.calls() + b.calls(), a.unpricedCalls() + b.unpricedCalls(),
                a.cost().add(b.cost()), a.inputCost().add(b.inputCost()), a.outputCost().add(b.outputCost()),
                a.promptTokens() + b.promptTokens(), a.completionTokens() + b.completionTokens(),
                a.pricedTokens() + b.pricedTokens());
    }

    private static String same(String a, String b) {
        return a != null && a.equals(b) ? a : null;
    }

    private static BigDecimal perMillion(CostRow row) {
        return row.pricedTokens() == 0 ? null
                : row.cost().multiply(MILLION).divide(BigDecimal.valueOf(row.pricedTokens()), 6, RoundingMode.HALF_UP);
    }
}
