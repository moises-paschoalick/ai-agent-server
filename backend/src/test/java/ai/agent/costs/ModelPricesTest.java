package ai.agent.costs;

import ai.agent.llm.DiscoveredModel;
import ai.agent.llm.ModelPricing;
import ai.agent.llm.ResolvedModel;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ModelPricesTest {

    private static final ModelPricing PRICE = new ModelPricing(0.5, 3);

    private final ModelPrices prices = new ModelPrices(
            model -> switch (model) {
                case "fast" -> new ResolvedModel("openrouter", "google/gemini-3-flash", null);
                default -> new ResolvedModel(model.substring(0, model.indexOf(':')), model.substring(model.indexOf(':') + 1), null);
            },
            (provider, name) -> Map.of("openrouter/google/gemini-3-flash",
                    new DiscoveredModel(name, null, null, 0, true, null, null, null, PRICE)).get(provider + "/" + name));

    @Test
    void knownModelAndAliasHaveThePrice() {
        assertThat(prices.pricing("openrouter:google/gemini-3-flash")).isEqualTo(PRICE);
        assertThat(prices.pricing("fast")).isEqualTo(PRICE);
    }

    @Test
    void unknownOrEmptyCacheHasNoPrice() {
        assertThat(prices.pricing("openai:gpt-unknown")).isNull();
        assertThat(prices.pricing(null)).isNull();
        assertThat(ModelPrices.none().pricing("fast")).isNull();
    }
}
