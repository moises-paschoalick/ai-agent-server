package ai.agent.knowledge;

import ai.agent.knowledge.KnowledgeStore.Stats;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.List;

/** The JSON of /knowledge-bases. */
public final class KnowledgeViews {

    private KnowledgeViews() {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Base(String id, String name, String description, String embeddingModel, long createdAt, Documents documents,
                       int chunks, List<Usage> assistants) {

        static Base of(KnowledgeBase b, Stats stats, List<KnowledgeService.Usage> usedBy) {
            Stats s = stats == null ? Stats.EMPTY : stats;
            return new Base(b.id(), b.name(), b.description(), b.embeddingModel(), b.createdAt(),
                    new Documents(s.total(), s.completed(), s.inProgress(), s.failed()), s.chunks(),
                    usedBy.stream().map(u -> new Usage(u.id(), u.name(), u.chunks(), u.overLimit())).toList());
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Documents(int total, int completed, int inProgress, int failed) {}

    /** {@code chunks}: of every base of the assistant. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Usage(String id, String name, int chunks, boolean overLimit) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Document(String id, String name, String mimeType, int size, String status, String errorCode, String error,
                           int skippedPages, List<Integer> skippedPageNumbers, int chunks, int tokens, long createdAt, String sourceUrl) {

        static Document of(KnowledgeDocument d) {
            return new Document(d.fileId(), d.name(), d.mimeType(), d.size(), d.status(), d.errorCode(), d.error(),
                    d.skippedPages(), d.skippedPageNumbers(), d.chunks(), d.tokens(), d.createdAt(), d.sourceUrl());
        }
    }
}
