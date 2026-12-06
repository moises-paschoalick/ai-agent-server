package ai.agent.llm;

import java.util.List;

/**
 * One model offered to clients (GET /v1/models). {@code id} is a valid {@code model} value
 * ("provider:model" or an alias); {@code ownedBy} is the provider id, or "alias";
 * {@code favorite} marks the default model, the aliases and the declared models;
 * {@code inputModalities} is null when unknown.
 */
public record ModelEntry(String id, String ownedBy, String displayName, Integer contextWindow, long created,
                         boolean favorite, List<String> inputModalities) {

    public ModelEntry(String id, String ownedBy, String displayName, Integer contextWindow, long created,
                      boolean favorite) {
        this(id, ownedBy, displayName, contextWindow, created, favorite, null);
    }
}
