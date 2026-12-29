package ai.agent.api.v1.dto;

import ai.agent.knowledge.KnowledgeBase;
import ai.agent.knowledge.KnowledgeDocument;
import ai.agent.knowledge.KnowledgeFile;
import ai.agent.knowledge.KnowledgeStore.Match;
import ai.agent.knowledge.KnowledgeStore.Stats;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.List;
import java.util.Map;

/** The files and vector stores in the format of the OpenAI API, over the knowledge bases. */
public final class VectorStoreViews {

    private VectorStoreViews() {}

    /** {@code status} is "uploaded" while the captions of a video did not come. */
    public record FileView(String id, String object, int bytes, long created_at, String filename, String purpose, String status) {

        public static FileView of(KnowledgeFile f) {
            return new FileView(f.id(), "file", f.size(), f.createdAt(), f.name(), "assistants", f.waitsForText() ? "uploaded" : "processed");
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record FileCounts(int inProgress, int completed, int failed, int cancelled, int total) {

        static FileCounts of(Stats s) {
            return new FileCounts(s.inProgress(), s.completed(), s.failed(), 0, s.total());
        }

        static FileCounts of(List<KnowledgeDocument> documents) {
            int[] counts = new int[3];
            documents.forEach(d -> counts[KnowledgeDocument.IN_PROGRESS.equals(d.status()) ? 0
                    : KnowledgeDocument.COMPLETED.equals(d.status()) ? 1 : 2]++);
            return new FileCounts(counts[0], counts[1], counts[2], 0, documents.size());
        }

        String status() {
            return inProgress > 0 ? "in_progress" : "completed";
        }
    }

    /** They never expire here. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record VectorStoreView(String id, String object, long createdAt, String name, long usageBytes, FileCounts fileCounts,
                                  String status, Object expiresAfter, Long expiresAt, long lastActiveAt, Map<String, String> metadata) {

        public static VectorStoreView of(KnowledgeBase b, Stats stats) {
            FileCounts counts = stats == null ? new FileCounts(0, 0, 0, 0, 0) : FileCounts.of(stats);
            return new VectorStoreView(b.id(), "vector_store", b.createdAt(), b.name(), stats == null ? 0 : stats.bytes(), counts,
                    counts.status(), null, null, b.createdAt(), b.metadata());
        }
    }

    public record LastError(String code, String message) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record StaticChunking(int maxChunkSizeTokens, int chunkOverlapTokens) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record VectorStoreFileView(String id, String object, int usageBytes, long createdAt, String vectorStoreId, String status,
                                      LastError lastError, Map<String, Object> chunkingStrategy, Map<String, Object> attributes) {

        public static VectorStoreFileView of(KnowledgeDocument d) {
            return new VectorStoreFileView(d.fileId(), "vector_store.file", d.size(), d.createdAt(), d.baseId(), d.status(),
                    d.error() == null ? null : new LastError(d.errorCode(), d.error()),
                    Map.of("type", "static", "static", new StaticChunking(d.chunkSize(), d.chunkOverlap())), Map.of());
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record FileBatchView(String id, String object, long createdAt, String vectorStoreId, String status, FileCounts fileCounts) {

        public static FileBatchView of(String id, List<KnowledgeDocument> documents) {
            FileCounts counts = FileCounts.of(documents);
            return new FileBatchView(id, "vector_store.file_batch", documents.getFirst().createdAt(), documents.getFirst().baseId(),
                    counts.status(), counts);
        }
    }

    public record Text(String type, String text) {}

    /** {@code attributes} has the page of a PDF: the OpenAI format has no other place for it. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record SearchResult(String fileId, String filename, double score, Map<String, Object> attributes, List<Text> content) {

        public static SearchResult of(Match m) {
            return new SearchResult(m.fileId(), m.fileName(), m.score(), m.page() == null ? Map.of() : Map.of("page", m.page()),
                    List.of(new Text("text", m.content())));
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record SearchPage(String object, List<String> searchQuery, List<SearchResult> data, boolean hasMore, String nextPage) {

        public static SearchPage of(List<String> queries, List<Match> matches) {
            return new SearchPage("vector_store.search_results.page", queries, matches.stream().map(SearchResult::of).toList(), false, null);
        }
    }
}
