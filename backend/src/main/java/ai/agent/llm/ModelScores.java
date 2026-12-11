package ai.agent.llm;

/**
 * How a model ranks: {@code intelligence} is the Artificial Analysis Intelligence Index (0 to 100) and
 * {@code popularity} the position in OpenRouter's weekly top (1 is the most used); each null when unknown.
 */
public record ModelScores(Integer intelligence, Integer popularity) {

    /** Null when neither is known, so the API shows {@code scores: null}. */
    public static ModelScores of(Integer intelligence, Integer popularity) {
        return intelligence == null && popularity == null ? null : new ModelScores(intelligence, popularity);
    }
}
