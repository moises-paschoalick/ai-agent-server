package ai.agent.llm;

import java.util.List;

/**
 * One model offered to clients (GET /v1/models). {@code id} is a valid {@code model} value
 * ("provider:model" or an alias); {@code ownedBy} is the provider id, or "alias";
 * {@code favorite} marks the default model, the aliases and the declared models;
 * {@code inputModalities}, {@code outputModalities}, {@code supportsTools}, {@code pricing} and
 * {@code scores} are null
 * when unknown.
 */
public record ModelEntry(String id, String ownedBy, String displayName, Integer contextWindow, long created,
                         boolean favorite, List<String> inputModalities, List<String> outputModalities,
                         Boolean supportsTools, ModelPricing pricing, ModelScores scores) {

    public ModelEntry(String id, String ownedBy, String displayName, Integer contextWindow, long created,
                      boolean favorite, List<String> inputModalities, List<String> outputModalities,
                      Boolean supportsTools, ModelPricing pricing) {
        this(id, ownedBy, displayName, contextWindow, created, favorite, inputModalities, outputModalities,
                supportsTools, pricing, null);
    }

    public ModelEntry(String id, String ownedBy, String displayName, Integer contextWindow, long created,
                      boolean favorite, List<String> inputModalities, List<String> outputModalities,
                      Boolean supportsTools) {
        this(id, ownedBy, displayName, contextWindow, created, favorite, inputModalities, outputModalities,
                supportsTools, null, null);
    }

    public ModelEntry(String id, String ownedBy, String displayName, Integer contextWindow, long created,
                      boolean favorite, List<String> inputModalities, List<String> outputModalities) {
        this(id, ownedBy, displayName, contextWindow, created, favorite, inputModalities, outputModalities, null);
    }

    public ModelEntry(String id, String ownedBy, String displayName, Integer contextWindow, long created,
                      boolean favorite, List<String> inputModalities) {
        this(id, ownedBy, displayName, contextWindow, created, favorite, inputModalities, null, null);
    }

    public ModelEntry(String id, String ownedBy, String displayName, Integer contextWindow, long created,
                      boolean favorite) {
        this(id, ownedBy, displayName, contextWindow, created, favorite, null, null, null);
    }
}
