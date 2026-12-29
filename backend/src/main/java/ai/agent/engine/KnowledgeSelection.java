package ai.agent.engine;

import java.util.List;

/** The bases an execution may search and how: they come from the assistant, never from what the model asks. */
public record KnowledgeSelection(List<String> baseIds, int maxResults, double minScore) {

    private static final KnowledgeSelection NONE = new KnowledgeSelection(List.of(), 0, 0);

    public KnowledgeSelection {
        baseIds = baseIds == null ? List.of() : List.copyOf(baseIds);
    }

    public static KnowledgeSelection none() {
        return NONE;
    }
}
