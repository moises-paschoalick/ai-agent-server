package ai.agent.knowledge;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Bases, files, documents and their indexed chunks. Exists only with PostgreSQL. */
public interface KnowledgeStore {

    /** {@code page} is null out of PDFs. */
    record Chunk(Integer page, String content, float[] embedding) {}

    /** {@code score}: cosine similarity, from 0 to 1. */
    record Match(String baseId, String fileId, String fileName, int position, Integer page, String content, double score) {}

    /** {@code chunks}: of the completed documents; {@code bytes}: of every file. */
    record Stats(int completed, int inProgress, int failed, int chunks, long bytes) {

        static final Stats EMPTY = new Stats(0, 0, 0, 0, 0);

        public int total() {
            return completed + inProgress + failed;
        }
    }

    enum Completion {
        DONE,
        /** The document was removed (or removed and added again) during the indexing. */
        GONE,
        /** The base would have more chunks than it can. */
        BASE_FULL
    }

    List<KnowledgeBase> bases();

    Optional<KnowledgeBase> base(String id);

    void createBase(KnowledgeBase base);

    /** Name, description and metadata. */
    void updateBase(KnowledgeBase base);

    /** Also deletes its documents, and the panel's files that no other base uses. */
    boolean deleteBase(String id);

    void createFile(KnowledgeFile file, byte[] bytes);

    List<KnowledgeFile> files();

    Optional<KnowledgeFile> file(String id);

    Optional<byte[]> fileContent(String id);

    /** Also takes it out of every base. */
    boolean deleteFile(String id);

    /** In progress, with no attempts. False when the file is already in the base. */
    boolean addDocument(String baseId, String fileId, int chunkSize, int chunkOverlap, String batchId, long createdAt);

    List<KnowledgeDocument> documents(String baseId);

    /** Of every base, in the order they were added. */
    List<KnowledgeDocument> documentsInProgress();

    Optional<KnowledgeDocument> document(String baseId, String fileId);

    /** Keeps the file. */
    boolean deleteDocument(String baseId, String fileId);

    /** Deletes a file sent by the panel when no base uses it. */
    void deleteUnusedPanelFile(String fileId);

    /** Counts one more attempt before the work starts; false when the document is gone. */
    boolean startAttempt(KnowledgeDocument document);

    /** The server stopped normally: the attempt does not count. */
    void giveBackAttempt(KnowledgeDocument document);

    /** Writes the chunks and marks the document completed, all or nothing. */
    Completion complete(KnowledgeDocument document, List<Chunk> chunks, int tokens, List<Integer> skippedPages, int maxChunksPerBase);

    void fail(KnowledgeDocument document, String code, String message);

    /** A failed document back to in progress, with no attempts; false when it is not failed. */
    boolean retry(String baseId, String fileId);

    /** A document whose file is saved with it. */
    void createDocument(String baseId, KnowledgeFile file, byte[] bytes, int chunkSize, int chunkOverlap);

    /**
     * A document of a video, still without its text. When the base already has the video, nothing is created and the id of
     * that document is returned.
     */
    Optional<String> createVideo(String baseId, KnowledgeFile file, int chunkSize, int chunkOverlap);

    /** The request made for the text of a video, or null for none; false when the file is gone. */
    boolean saveRun(String fileId, String runId);

    /** The text of a video, with its title; false when the file is gone. */
    boolean saveText(String fileId, String name, byte[] text);

    /** Puts a document already in the base in a batch. */
    void assignBatch(String baseId, String fileId, String batchId);

    /** Documents, chunks and bytes of each base; a base without documents is absent. */
    Map<String, Stats> stats();

    /** The nearest chunks of the bases, best first. Compares with every chunk of them (exact search). */
    List<Match> search(Collection<String> baseIds, float[] query, int limit);
}
