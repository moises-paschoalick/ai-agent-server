package ai.agent.knowledge;

import java.util.List;

/**
 * A file in a base and how its indexing went. {@code seq} tells a file added again from the one removed before;
 * {@code attempts} counts the indexings that started and did not finish. {@code skippedPageNumbers} is empty in a document
 * indexed before the numbers were kept, even with {@code skippedPages}. {@code sourceUrl}: the video it comes from, or null.
 */
public record KnowledgeDocument(String baseId, String fileId, long seq, String name, int size, String mimeType, String status,
                                String errorCode, String error, int attempts, int skippedPages, List<Integer> skippedPageNumbers,
                                int chunks, int tokens, int chunkSize, int chunkOverlap, String batchId, long createdAt,
                                String sourceUrl) {

    public static final String IN_PROGRESS = "in_progress";
    public static final String COMPLETED = "completed";
    public static final String FAILED = "failed";

    /** A video whose captions did not come yet. */
    public boolean waitsForText() {
        return sourceUrl != null && size == 0;
    }
}
