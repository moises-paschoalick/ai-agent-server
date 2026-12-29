package ai.agent.audit;

import java.math.BigDecimal;

/**
 * Sums of the calls of one model, thread and assistant. {@code operation}: what an embedding call was for (index, search
 * or check), null for a chat model. {@code pricedTokens} counts only the tokens of
 * calls with a known cost, for the average cost per 1M tokens.
 */
public record CostRow(String model, String threadId, String assistantId, String operation, long calls, long unpricedCalls,
                      BigDecimal cost, BigDecimal inputCost, BigDecimal outputCost, long promptTokens,
                      long completionTokens, long pricedTokens) {

    /** An embedding call with no operation in its detail. */
    public static final String OTHER = "other";

    static CostRow of(AuditEvent e) {
        String operation = AuditEvent.EMBEDDING_CALL.equals(e.type()) ? String.valueOf(e.detail().getOrDefault("operation", OTHER)) : null;
        boolean priced = e.costUsd() != null;
        long prompt = e.promptTokens() == null ? 0 : e.promptTokens();
        long completion = e.completionTokens() == null ? 0 : e.completionTokens();
        return new CostRow(e.model(), e.threadId(), e.assistantId(), operation, 1, priced ? 0 : 1,
                priced ? e.costUsd() : BigDecimal.ZERO,
                e.inputCostUsd() == null ? BigDecimal.ZERO : e.inputCostUsd(),
                e.outputCostUsd() == null ? BigDecimal.ZERO : e.outputCostUsd(),
                prompt, completion, priced ? prompt + completion : 0);
    }
}
