package ai.agent.knowledge;

import ai.agent.assistants.Assistant;
import ai.agent.assistants.AssistantRepository;
import ai.agent.assistants.KnowledgeLinks;
import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.common.Ids;
import ai.agent.errors.ApiException;
import ai.agent.errors.ConflictException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.knowledge.KnowledgeStore.Match;
import ai.agent.knowledge.KnowledgeStore.Stats;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * The knowledge bases, their files and documents, for /knowledge-bases, /v1/files and /v1/vector_stores. Each change
 * leaves an audit event with ids only.
 */
@Service
public class KnowledgeService implements KnowledgeLinks {

    static final int MAX_NAME = 100;
    static final int MAX_DESCRIPTION = 500;
    static final int MAX_FILE_NAME = 255;
    static final int MAX_FILE_BYTES = 20 * 1024 * 1024;
    static final int MAX_BASES = 10;
    static final String YOUTUBE_UNAVAILABLE = "youtube_unavailable";

    /** An assistant with the base linked: {@code chunks} are of all its bases. */
    public record Usage(String id, String name, int chunks, boolean overLimit) {}

    /** How a file is split: tokens of each chunk and tokens repeated from the last one. */
    public record Split(int size, int overlap) {

        public static final Split AUTO = new Split(Chunker.DEFAULT_SIZE, Chunker.DEFAULT_OVERLAP);
    }

    private final ObjectProvider<KnowledgeStore> stores;
    private final KnowledgeAvailability availability;
    private final Embeddings embeddings;
    private final KnowledgeIndexer indexer;
    private final ApifyTranscripts apify;
    private final TranscriptFetcher transcripts;
    private final AssistantRepository assistants;
    private final AuditLog audit;
    private final Clock clock;
    private final int maxChunks;

    public KnowledgeService(ObjectProvider<KnowledgeStore> stores, KnowledgeAvailability availability, Embeddings embeddings,
                            KnowledgeIndexer indexer, ApifyTranscripts apify, TranscriptFetcher transcripts,
                            AssistantRepository assistants, AuditLog audit, Clock clock,
                            @Value("${agent.knowledge.max-chunks:40000}") int maxChunks) {
        this.stores = stores;
        this.availability = availability;
        this.embeddings = embeddings;
        this.indexer = indexer;
        this.apify = apify;
        this.transcripts = transcripts;
        this.assistants = assistants;
        this.audit = audit;
        this.clock = clock;
        this.maxChunks = maxChunks;
    }

    public int maxChunksPerAssistant() {
        return maxChunks;
    }

    public boolean youtubeAvailable() {
        return apify.available();
    }

    public List<KnowledgeBase> bases() {
        return store().bases();
    }

    public KnowledgeBase base(String id) {
        return store().base(id).orElseThrow(() -> new NotFoundException("No knowledge base found with id '" + id + "'."));
    }

    public Map<String, Stats> stats() {
        return store().stats();
    }

    /** The assistants with the base linked, by {@code stats}. */
    public List<Usage> usedBy(String baseId, Map<String, Stats> stats) {
        return assistants.findAll().stream().filter(a -> a.fileSearch().baseIds().contains(baseId)).map(a -> {
            int chunks = chunks(a.fileSearch().baseIds(), stats);
            return new Usage(a.id(), a.name(), chunks, chunks > maxChunks);
        }).toList();
    }

    /** With a name no other base has. */
    public KnowledgeBase create(String name, String description, String embeddingModel) {
        store();
        String checked = uniqueName(name, null);
        return create(Ids.newId("vs_"), checked, description(description), embeddings.modelOrDefault(embeddingModel), Map.of());
    }

    /** With the default model; the name is the id when there is none, and may be repeated. */
    public KnowledgeBase createVectorStore(String name, Map<String, String> metadata) {
        store();
        String id = Ids.newId("vs_");
        return create(id, blank(name) ? id : name.strip(), null, embeddings.modelOrDefault(null), metadata);
    }

    private KnowledgeBase create(String id, String name, String description, String model, Map<String, String> metadata) {
        int dimensions = embeddings.check(model);
        KnowledgeBase base = new KnowledgeBase(id, name, description, model, dimensions, metadata, now());
        store().createBase(base);
        audited("knowledge_base_created", id, null);
        return base;
    }

    /** Null fields stay as they are. */
    public KnowledgeBase edit(String id, String name, String description) {
        KnowledgeBase base = base(id);
        return save(new KnowledgeBase(id, name == null ? base.name() : uniqueName(name, id),
                description == null ? base.description() : description(description), base.embeddingModel(), base.dimensions(),
                base.metadata(), base.createdAt()));
    }

    public KnowledgeBase editVectorStore(String id, String name, Map<String, String> metadata) {
        KnowledgeBase base = base(id);
        return save(new KnowledgeBase(id, blank(name) ? base.name() : name.strip(), base.description(), base.embeddingModel(),
                base.dimensions(), metadata == null ? base.metadata() : metadata, base.createdAt()));
    }

    private KnowledgeBase save(KnowledgeBase base) {
        store().updateBase(base);
        audited("knowledge_base_updated", base.id(), null);
        return base;
    }

    /** Also takes it out of the assistants. */
    public void delete(String id) {
        base(id);
        for (Assistant assistant : assistants.findAll()) {
            List<String> bases = assistant.fileSearch().baseIds();
            if (bases.contains(id)) {
                assistants.save(assistant.withFileSearch(assistant.fileSearch()
                        .withBases(bases.stream().filter(b -> !b.equals(id)).toList())));
            }
        }
        store().deleteBase(id);
        audited("knowledge_base_deleted", id, null);
    }

    public List<KnowledgeDocument> documents(String baseId) {
        base(baseId);
        return store().documents(baseId);
    }

    public KnowledgeDocument document(String baseId, String fileId) {
        base(baseId);
        return store().document(baseId, fileId)
                .orElseThrow(() -> new NotFoundException("No document found with id '" + fileId + "' in this base."));
    }

    /** A file sent to a base; the indexing starts by itself. */
    public KnowledgeDocument upload(String baseId, String name, byte[] bytes) {
        base(baseId);
        String fileName = fileName(name);
        size(bytes);
        return add(baseId, fileName, DocumentReader.mimeType(fileName, bytes), bytes);
    }

    /** A text pasted in the panel, indexed as a document. */
    public KnowledgeDocument paste(String baseId, String name, String text) {
        base(baseId);
        if (blank(text)) {
            throw new ValidationException("text is required", "text");
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        size(bytes);
        String fileName = fileName(name);
        DocumentReader.requireText(fileName, bytes);
        return add(baseId, fileName, DocumentReader.TEXT, bytes);
    }

    /** The captions of a YouTube video, fetched and indexed in the background. {@code language} may be null. */
    public KnowledgeDocument addVideo(String baseId, String link, String language) {
        base(baseId);
        YoutubeVideo video = YoutubeVideo.of(link, language);
        if (!apify.available()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "server_error", YOUTUBE_UNAVAILABLE,
                    "YouTube videos need an Apify account: set APIFY_TOKEN on the server.");
        }
        KnowledgeFile file = new KnowledgeFile(Ids.newId("file-"), video.provisionalName(), DocumentReader.TEXT, 0, KnowledgeFile.PANEL,
                now(), video);
        try {
            store().createVideo(baseId, file, Split.AUTO.size(), Split.AUTO.overlap()).ifPresent(existing -> {
                throw new ConflictException("This video is already in the base, as the document '" + existing + "'.");
            });
        } catch (DataIntegrityViolationException e) {
            base(baseId); // deleted meanwhile
            throw e;
        }
        return queued(baseId, file.id());
    }

    private KnowledgeDocument add(String baseId, String name, String mimeType, byte[] bytes) {
        KnowledgeFile file = new KnowledgeFile(Ids.newId("file-"), name, mimeType, bytes.length, KnowledgeFile.PANEL, now());
        try {
            store().createDocument(baseId, file, bytes, Split.AUTO.size(), Split.AUTO.overlap());
        } catch (DataIntegrityViolationException e) {
            base(baseId); // deleted meanwhile
            throw e;
        }
        return queued(baseId, file.id());
    }

    private KnowledgeDocument queued(String baseId, String fileId) {
        KnowledgeDocument document = document(baseId, fileId);
        process(document);
        audited("knowledge_document_added", baseId, fileId);
        return document;
    }

    public KnowledgeDocument retry(String baseId, String fileId) {
        document(baseId, fileId);
        if (!store().retry(baseId, fileId)) {
            throw new ConflictException("Only a failed document can be tried again.");
        }
        KnowledgeDocument document = document(baseId, fileId);
        process(document);
        audited("knowledge_document_retried", baseId, fileId);
        return document;
    }

    private void process(KnowledgeDocument document) {
        if (document.waitsForText()) {
            transcripts.submit(document);
        } else {
            indexer.submit(document);
        }
    }

    /** Takes the document out of the base; a file sent by the panel goes with the last base that has it. */
    public void removeDocument(String baseId, String fileId) {
        detach(baseId, fileId);
        store().deleteUnusedPanelFile(fileId);
    }

    /** Takes the file out of the base and keeps it. */
    public void detach(String baseId, String fileId) {
        document(baseId, fileId);
        store().deleteDocument(baseId, fileId);
        audited("knowledge_document_removed", baseId, fileId);
    }

    /** A file already sent goes into the base; one already there stays as it is. {@code batchId} may be null. */
    public KnowledgeDocument attach(String baseId, String fileId, Split split, String batchId) {
        base(baseId);
        file(fileId);
        if (store().addDocument(baseId, fileId, split.size(), split.overlap(), batchId, now())) {
            return queued(baseId, fileId);
        }
        if (batchId != null) {
            store().assignBatch(baseId, fileId, batchId);
        }
        return document(baseId, fileId);
    }

    public KnowledgeFile createFile(String name, byte[] bytes) {
        KnowledgeStore store = store();
        String fileName = fileName(name);
        size(bytes);
        KnowledgeFile file = new KnowledgeFile(Ids.newId("file-"), fileName, DocumentReader.mimeType(fileName, bytes), bytes.length,
                KnowledgeFile.V1, now());
        store.createFile(file, bytes);
        audit.record(AuditEvent.of("knowledge_file_created").withDetail(Map.of("file_id", file.id())));
        return file;
    }

    public List<KnowledgeFile> files() {
        return store().files();
    }

    public KnowledgeFile file(String id) {
        return store().file(id).orElseThrow(() -> new NotFoundException("No file found with id '" + id + "'."));
    }

    public byte[] fileContent(String id) {
        return store().fileContent(id).orElseThrow(() -> new NotFoundException("No file found with id '" + id + "'."));
    }

    public void deleteFile(String id) {
        if (!store().deleteFile(id)) {
            throw new NotFoundException("No file found with id '" + id + "'.");
        }
        audit.record(AuditEvent.of("knowledge_file_deleted").withDetail(Map.of("file_id", id)));
    }

    /** The bases of {@code ids} that exist, in that order; none while the bases are unavailable. */
    List<KnowledgeBase> existing(List<String> ids) {
        if (ids.isEmpty() || !availability.available()) {
            return List.of();
        }
        Map<String, KnowledgeBase> all = store().bases().stream().collect(Collectors.toMap(KnowledgeBase::id, b -> b));
        return ids.stream().map(all::get).filter(Objects::nonNull).toList();
    }

    /** The nearest chunks to the question, best first; the bases have the same embedding model. */
    public List<Match> search(List<KnowledgeBase> bases, String query, int limit, double minScore, Embeddings.Scope scope) {
        if (bases.isEmpty()) {
            return List.of();
        }
        float[] vector = embeddings.embed(bases.getFirst().embeddingModel(), List.of(query), Embeddings.Operation.SEARCH, scope).getFirst();
        return store().search(bases.stream().map(KnowledgeBase::id).toList(), vector, limit).stream()
                .filter(m -> m.score() >= minScore).toList();
    }

    @Override
    public void check(List<String> ids, List<String> current) {
        store();
        if (ids.size() > MAX_BASES) {
            throw new ValidationException("An assistant can have at most " + MAX_BASES + " knowledge bases, got " + ids.size() + ".", PARAM);
        }
        List<KnowledgeBase> bases = existing(ids);
        List<String> found = bases.stream().map(KnowledgeBase::id).toList();
        ids.stream().filter(id -> !found.contains(id)).findFirst().ifPresent(id -> {
            throw new ValidationException("No vector store found with id '" + id + "'.", PARAM);
        });
        List<String> models = bases.stream().map(KnowledgeBase::embeddingModel).distinct().toList();
        if (models.size() > 1) {
            throw new ValidationException("The knowledge bases of an assistant must have the same embedding model, got "
                    + String.join(" and ", models) + ".", PARAM);
        }
        int chunks = chunks(ids, stats());
        // Bases grow after they are linked, so an assistant over the limit keeps the ones it has
        if (chunks > maxChunks && !current.containsAll(ids)) {
            throw new ValidationException("These knowledge bases have " + chunks + " chunks together; the limit of an assistant is "
                    + maxChunks + ".", PARAM);
        }
    }

    private static int chunks(List<String> baseIds, Map<String, Stats> stats) {
        return baseIds.stream().mapToInt(id -> stats.getOrDefault(id, Stats.EMPTY).chunks()).sum();
    }

    private KnowledgeStore store() {
        availability.require();
        return stores.getObject();
    }

    private String uniqueName(String name, String ownId) {
        if (blank(name)) {
            throw new ValidationException("name is required", "name");
        }
        String value = name.strip();
        if (value.length() > MAX_NAME) {
            throw new ValidationException("name must have at most " + MAX_NAME + " characters", "name");
        }
        if (store().bases().stream().anyMatch(b -> b.name().equalsIgnoreCase(value) && !b.id().equals(ownId))) {
            throw new ConflictException("There is already a knowledge base named '" + value + "'.");
        }
        return value;
    }

    private static String description(String value) {
        if (blank(value)) {
            return null;
        }
        if (value.strip().length() > MAX_DESCRIPTION) {
            throw new ValidationException("description must have at most " + MAX_DESCRIPTION + " characters", "description");
        }
        return value.strip();
    }

    /** Without the folders some browsers send, nor control characters. */
    private static String fileName(String name) {
        String value = name == null ? "" : name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1)
                .replaceAll("\\p{Cntrl}", " ").strip();
        if (value.isEmpty()) {
            throw new ValidationException("name is required", "name");
        }
        if (value.length() > MAX_FILE_NAME) {
            throw new ValidationException("The name of the file must have at most " + MAX_FILE_NAME + " characters", "name");
        }
        return value;
    }

    private static void size(byte[] bytes) {
        if (bytes.length > MAX_FILE_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "invalid_request_error", "file_too_large", "file",
                    "The file is larger than 20 MB, the limit.");
        }
    }

    private void audited(String type, String baseId, String fileId) {
        audit.record(AuditEvent.of(type).withDetail(fileId == null ? Map.of("base_id", baseId)
                : Map.of("base_id", baseId, "file_id", fileId)));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }
}
