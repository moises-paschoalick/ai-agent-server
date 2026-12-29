package ai.agent.persistence;

import ai.agent.knowledge.KnowledgeBase;
import ai.agent.knowledge.KnowledgeDocument;
import ai.agent.knowledge.KnowledgeFile;
import ai.agent.knowledge.KnowledgeStore;
import ai.agent.knowledge.YoutubeVideo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.core.type.TypeReference;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Knowledge bases in the tables of {@code db/knowledge}, with the vectors in pgvector. */
public class PostgresKnowledgeStore implements KnowledgeStore {

    private static final TypeReference<Map<String, String>> METADATA = new TypeReference<>() {};
    private static final int INSERT_BATCH = 200;
    private static final String FILE_COLUMNS = "SELECT id, name, mime_type, size, origin, created_at, source_id, source_language,"
            + " fetch_run_id FROM knowledge_files";
    private static final String DOCUMENTS = """
            SELECT d.*, f.name AS file_name, f.size AS file_size, f.mime_type, f.source_url FROM knowledge_documents d
            JOIN knowledge_files f ON f.id = d.file_id
            """;

    private final PostgresDatabase database;
    private final JdbcClient jdbc;
    private final JdbcTemplate batches;

    public PostgresKnowledgeStore(PostgresDatabase database) {
        this.database = database;
        this.jdbc = database.jdbc();
        this.batches = new JdbcTemplate(database.dataSource());
    }

    @Override
    public List<KnowledgeBase> bases() {
        return jdbc.sql("SELECT * FROM knowledge_bases ORDER BY seq").query((rs, n) -> base(rs)).list();
    }

    @Override
    public Optional<KnowledgeBase> base(String id) {
        return jdbc.sql("SELECT * FROM knowledge_bases WHERE id = ?").param(id).query((rs, n) -> base(rs)).optional();
    }

    @Override
    public void createBase(KnowledgeBase base) {
        jdbc.sql("""
                INSERT INTO knowledge_bases (id, name, description, embedding_model, dimensions, metadata, created_at)
                VALUES (?, ?, ?, ?, ?, ?::json, ?)
                """).params(base.id(), base.name(), base.description(), base.embeddingModel(), base.dimensions(),
                Json.write(base.metadata()), base.createdAt()).update();
    }

    @Override
    public void updateBase(KnowledgeBase base) {
        jdbc.sql("UPDATE knowledge_bases SET name = ?, description = ?, metadata = ?::json WHERE id = ?")
                .params(base.name(), base.description(), Json.write(base.metadata()), base.id()).update();
    }

    @Override
    public boolean deleteBase(String id) {
        return database.inTransaction(() -> {
            List<String> files = jdbc.sql("SELECT file_id FROM knowledge_documents WHERE base_id = ?").param(id)
                    .query(String.class).list();
            boolean deleted = jdbc.sql("DELETE FROM knowledge_bases WHERE id = ?").param(id).update() > 0;
            files.forEach(this::deleteUnusedPanelFile);
            return deleted;
        });
    }

    @Override
    public void createFile(KnowledgeFile file, byte[] bytes) {
        jdbc.sql("""
                INSERT INTO knowledge_files (id, name, mime_type, size, bytes, origin, created_at, source_url, source_id, source_language)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """).params(file.id(), file.name(), file.mimeType(), file.size(), bytes, file.origin(), file.createdAt(),
                file.video() == null ? null : file.video().url(), file.video() == null ? null : file.video().id(),
                file.video() == null ? null : file.video().language()).update();
    }

    @Override
    public List<KnowledgeFile> files() {
        return jdbc.sql(FILE_COLUMNS + " ORDER BY seq").query((rs, n) -> file(rs)).list();
    }

    @Override
    public Optional<KnowledgeFile> file(String id) {
        return jdbc.sql(FILE_COLUMNS + " WHERE id = ?").param(id).query((rs, n) -> file(rs)).optional();
    }

    @Override
    public Optional<byte[]> fileContent(String id) {
        return jdbc.sql("SELECT bytes FROM knowledge_files WHERE id = ?").param(id).query((rs, n) -> rs.getBytes(1)).optional();
    }

    @Override
    public boolean deleteFile(String id) {
        return jdbc.sql("DELETE FROM knowledge_files WHERE id = ?").param(id).update() > 0;
    }

    @Override
    public boolean addDocument(String baseId, String fileId, int chunkSize, int chunkOverlap, String batchId, long createdAt) {
        return jdbc.sql("""
                INSERT INTO knowledge_documents (base_id, file_id, status, chunk_size, chunk_overlap, batch_id, created_at)
                VALUES (?, ?, 'in_progress', ?, ?, ?, ?) ON CONFLICT DO NOTHING
                """).params(baseId, fileId, chunkSize, chunkOverlap, batchId, createdAt).update() > 0;
    }

    @Override
    public List<KnowledgeDocument> documents(String baseId) {
        return jdbc.sql(DOCUMENTS + "WHERE d.base_id = ? ORDER BY d.seq").param(baseId).query((rs, n) -> document(rs)).list();
    }

    @Override
    public List<KnowledgeDocument> documentsInProgress() {
        return jdbc.sql(DOCUMENTS + "WHERE d.status = 'in_progress' ORDER BY d.seq").query((rs, n) -> document(rs)).list();
    }

    @Override
    public Optional<KnowledgeDocument> document(String baseId, String fileId) {
        return jdbc.sql(DOCUMENTS + "WHERE d.base_id = ? AND d.file_id = ?").params(baseId, fileId)
                .query((rs, n) -> document(rs)).optional();
    }

    @Override
    public boolean deleteDocument(String baseId, String fileId) {
        return jdbc.sql("DELETE FROM knowledge_documents WHERE base_id = ? AND file_id = ?").params(baseId, fileId).update() > 0;
    }

    @Override
    public void deleteUnusedPanelFile(String fileId) {
        jdbc.sql("""
                DELETE FROM knowledge_files WHERE id = ? AND origin = 'panel'
                    AND NOT EXISTS (SELECT 1 FROM knowledge_documents WHERE file_id = knowledge_files.id)
                """).param(fileId).update();
    }

    @Override
    public boolean startAttempt(KnowledgeDocument document) {
        return jdbc.sql("UPDATE knowledge_documents SET attempts = attempts + 1 WHERE seq = ? AND status = 'in_progress'")
                .param(document.seq()).update() > 0;
    }

    @Override
    public void giveBackAttempt(KnowledgeDocument document) {
        jdbc.sql("""
                UPDATE knowledge_documents SET attempts = greatest(attempts - 1, 0) WHERE seq = ? AND status = 'in_progress'
                """).param(document.seq()).update();
    }

    @Override
    public Completion complete(KnowledgeDocument document, List<Chunk> chunks, int tokens, List<Integer> skippedPages, int maxChunksPerBase) {
        return database.inTransaction(() -> {
            // Two documents of the same base finish one after the other, or both could pass the limit
            jdbc.sql("SELECT id FROM knowledge_bases WHERE id = ? FOR UPDATE").param(document.baseId()).query(String.class).optional();
            int indexed = jdbc.sql("SELECT coalesce(sum(chunks), 0) FROM knowledge_documents WHERE base_id = ? AND status = 'completed'")
                    .param(document.baseId()).query(Integer.class).single();
            if (indexed + chunks.size() > maxChunksPerBase) {
                return Completion.BASE_FULL;
            }
            int updated = jdbc.sql("""
                    UPDATE knowledge_documents SET status = 'completed', error_code = NULL, error = NULL, attempts = 0,
                        chunks = ?, tokens = ?, skipped_pages = ?, skipped_page_numbers = ?::integer[]
                    WHERE seq = ? AND status = 'in_progress'
                    """).params(chunks.size(), tokens, skippedPages.size(),
                            skippedPages.toString().replace('[', '{').replace(']', '}'), document.seq()).update();
            if (updated == 0) {
                return Completion.GONE;
            }
            List<Object[]> rows = new ArrayList<>(INSERT_BATCH);
            for (int i = 0; i < chunks.size(); i++) {
                Chunk chunk = chunks.get(i);
                rows.add(new Object[]{document.baseId(), document.fileId(), i, chunk.page(), chunk.content(), vector(chunk.embedding())});
                if (rows.size() == INSERT_BATCH || i == chunks.size() - 1) {
                    batches.batchUpdate("""
                            INSERT INTO knowledge_chunks (base_id, file_id, position, page, content, embedding)
                            VALUES (?, ?, ?, ?::integer, ?, ?::halfvec)
                            """, rows);
                    rows.clear();
                }
            }
            return Completion.DONE;
        });
    }

    @Override
    public void fail(KnowledgeDocument document, String code, String message) {
        jdbc.sql("UPDATE knowledge_documents SET status = 'failed', error_code = ?, error = ? WHERE seq = ? AND status = 'in_progress'")
                .params(code, message, document.seq()).update();
    }

    @Override
    public boolean retry(String baseId, String fileId) {
        return jdbc.sql("""
                UPDATE knowledge_documents SET status = 'in_progress', error_code = NULL, error = NULL, attempts = 0
                WHERE base_id = ? AND file_id = ? AND status = 'failed'
                """).params(baseId, fileId).update() > 0;
    }

    @Override
    public void createDocument(String baseId, KnowledgeFile file, byte[] bytes, int chunkSize, int chunkOverlap) {
        database.inTransaction(() -> {
            createFile(file, bytes);
            addDocument(baseId, file.id(), chunkSize, chunkOverlap, null, file.createdAt());
        });
    }

    @Override
    public Optional<String> createVideo(String baseId, KnowledgeFile file, int chunkSize, int chunkOverlap) {
        return database.inTransaction(() -> {
            // Two requests with the same video wait for each other, or both would pay for it
            jdbc.sql("SELECT id FROM knowledge_bases WHERE id = ? FOR UPDATE").param(baseId).query(String.class).optional();
            Optional<String> existing = jdbc.sql("""
                    SELECT f.id FROM knowledge_files f JOIN knowledge_documents d ON d.file_id = f.id
                    WHERE d.base_id = ? AND f.source_id = ? LIMIT 1
                    """).params(baseId, file.video().id()).query(String.class).optional();
            if (existing.isEmpty()) {
                createDocument(baseId, file, new byte[0], chunkSize, chunkOverlap);
            }
            return existing;
        });
    }

    @Override
    public boolean saveRun(String fileId, String runId) {
        return jdbc.sql("UPDATE knowledge_files SET fetch_run_id = ? WHERE id = ?").params(runId, fileId).update() > 0;
    }

    @Override
    public boolean saveText(String fileId, String name, byte[] text) {
        return jdbc.sql("UPDATE knowledge_files SET name = ?, bytes = ?, size = ? WHERE id = ?")
                .params(name, text, text.length, fileId).update() > 0;
    }

    @Override
    public void assignBatch(String baseId, String fileId, String batchId) {
        jdbc.sql("UPDATE knowledge_documents SET batch_id = ? WHERE base_id = ? AND file_id = ?").params(batchId, baseId, fileId).update();
    }

    @Override
    public Map<String, Stats> stats() {
        Map<String, Stats> stats = new HashMap<>();
        jdbc.sql("""
                SELECT d.base_id, count(*) FILTER (WHERE status = 'completed') AS completed,
                    count(*) FILTER (WHERE status = 'in_progress') AS in_progress, count(*) FILTER (WHERE status = 'failed') AS failed,
                    coalesce(sum(chunks) FILTER (WHERE status = 'completed'), 0) AS chunks, sum(f.size) AS bytes
                FROM knowledge_documents d JOIN knowledge_files f ON f.id = d.file_id GROUP BY d.base_id
                """).query(rs -> {
                    stats.put(rs.getString("base_id"), new Stats(rs.getInt("completed"), rs.getInt("in_progress"), rs.getInt("failed"),
                            rs.getInt("chunks"), rs.getLong("bytes")));
                });
        return stats;
    }

    @Override
    public List<Match> search(Collection<String> baseIds, float[] query, int limit) {
        if (baseIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT c.*, f.name AS file_name FROM (
                    SELECT base_id, file_id, position, page, content, embedding <=> :query::halfvec AS distance
                    FROM knowledge_chunks WHERE base_id IN (:bases) ORDER BY distance LIMIT :limit) c
                JOIN knowledge_files f ON f.id = c.file_id
                ORDER BY c.distance, c.base_id, c.file_id, c.position
                """).param("query", vector(query)).param("bases", baseIds).param("limit", limit)
                .query((rs, n) -> new Match(rs.getString("base_id"), rs.getString("file_id"), rs.getString("file_name"),
                        rs.getInt("position"), (Integer) rs.getObject("page"), rs.getString("content"),
                        Math.clamp(1 - rs.getDouble("distance"), 0.0, 1.0))).list();
    }

    /** The text format of pgvector: {@code [0.1,0.2]}. */
    private static String vector(float[] values) {
        StringBuilder text = new StringBuilder(values.length * 12).append('[');
        for (int i = 0; i < values.length; i++) {
            text.append(i == 0 ? "" : ",").append(values[i]);
        }
        return text.append(']').toString();
    }

    private static KnowledgeBase base(ResultSet rs) throws SQLException {
        return new KnowledgeBase(rs.getString("id"), rs.getString("name"), rs.getString("description"),
                rs.getString("embedding_model"), rs.getInt("dimensions"), Json.read(rs.getString("metadata"), METADATA),
                rs.getLong("created_at"));
    }

    private static KnowledgeFile file(ResultSet rs) throws SQLException {
        return new KnowledgeFile(rs.getString("id"), rs.getString("name"), rs.getString("mime_type"), rs.getInt("size"),
                rs.getString("origin"), rs.getLong("created_at"), rs.getString("source_id") == null ? null
                : new YoutubeVideo(rs.getString("source_id"), rs.getString("source_language"), rs.getString("fetch_run_id")));
    }

    private static List<Integer> numbers(Array array) throws SQLException {
        return array == null ? List.of() : List.of((Integer[]) array.getArray());
    }

    private static KnowledgeDocument document(ResultSet rs) throws SQLException {
        return new KnowledgeDocument(rs.getString("base_id"), rs.getString("file_id"), rs.getLong("seq"),
                rs.getString("file_name"), rs.getInt("file_size"), rs.getString("mime_type"), rs.getString("status"),
                rs.getString("error_code"), rs.getString("error"), rs.getInt("attempts"), rs.getInt("skipped_pages"), numbers(rs.getArray("skipped_page_numbers")),
                rs.getInt("chunks"), rs.getInt("tokens"), rs.getInt("chunk_size"), rs.getInt("chunk_overlap"),
                rs.getString("batch_id"), rs.getLong("created_at"), rs.getString("source_url"));
    }
}
