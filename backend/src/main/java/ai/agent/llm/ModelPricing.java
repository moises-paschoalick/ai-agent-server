package ai.agent.llm;

/** Price of a model in US dollars per 1M tokens: {@code input} (prompt) and {@code output} (reply). */
public record ModelPricing(double input, double output) {

    /** Input plus output, the value the selector sorts by. */
    public double total() {
        return input + output;
    }
}
