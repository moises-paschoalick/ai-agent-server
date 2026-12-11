package ai.agent.costs;

import ai.agent.llm.ModelPricing;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Cost of one model call in US$, input and output apart; 10 decimal places. */
public record CallCost(BigDecimal input, BigDecimal output, BigDecimal total) {

    static final int SCALE = 10;
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    /** Tokens × price per 1M tokens; null without a price or without the token counts. */
    public static CallCost of(ModelPricing pricing, Integer promptTokens, Integer completionTokens) {
        if (pricing == null || promptTokens == null || completionTokens == null) {
            return null;
        }
        BigDecimal input = part(promptTokens, pricing.input());
        BigDecimal output = part(completionTokens, pricing.output());
        return new CallCost(input, output, input.add(output));
    }

    private static BigDecimal part(int tokens, double pricePerMillion) {
        return BigDecimal.valueOf(tokens).multiply(BigDecimal.valueOf(pricePerMillion))
                .divide(MILLION, SCALE, RoundingMode.HALF_UP);
    }

    /** Sum of two costs; unknown when either is (a turn with an unpriced call has no known cost). */
    public static BigDecimal plus(BigDecimal sum, BigDecimal cost) {
        return sum == null || cost == null ? null : sum.add(cost);
    }
}
