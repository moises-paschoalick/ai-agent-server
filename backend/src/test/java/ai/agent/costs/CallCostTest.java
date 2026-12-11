package ai.agent.costs;

import ai.agent.llm.ModelPricing;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class CallCostTest {

    @Test
    void tokensTimesThePricePerMillion() {
        CallCost cost = CallCost.of(new ModelPricing(0.5, 3), 1000, 200);

        assertThat(cost.input()).isEqualByComparingTo("0.0005");
        assertThat(cost.output()).isEqualByComparingTo("0.0006");
        assertThat(cost.total()).isEqualByComparingTo("0.0011");
    }

    @Test
    void noPriceOrNoTokensIsUnknownAndAFreeModelCostsZero() {
        assertThat(CallCost.of(null, 1000, 200)).isNull();
        assertThat(CallCost.of(new ModelPricing(0.5, 3), null, 200)).isNull();
        assertThat(CallCost.of(new ModelPricing(0, 0), 1000, 200).total()).isEqualByComparingTo("0");
    }

    @Test
    void anUnknownCostMakesTheSumUnknown() {
        assertThat(CallCost.plus(BigDecimal.ONE, BigDecimal.TEN)).isEqualByComparingTo("11");
        assertThat(CallCost.plus(BigDecimal.ONE, null)).isNull();
        assertThat(CallCost.plus(null, BigDecimal.ONE)).isNull();
    }
}
