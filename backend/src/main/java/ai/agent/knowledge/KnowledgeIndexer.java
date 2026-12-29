package ai.agent.knowledge;

import ai.agent.engine.LlmFailures;
import ai.agent.knowledge.KnowledgeStore.Chunk;
import ai.agent.media.MediaException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Indexes the documents in the background: reads, splits, embeds and, at the end, writes everything at once. The queue
 * is the documents in progress of the database: after a restart they start again. One whose indexing was interrupted
 * {@link #MAX_ATTEMPTS} times by a crash of the server fails instead, because it may be what brings the server down.
 */
@Slf4j
@Component
public class KnowledgeIndexer implements SmartLifecycle {

    static final int MAX_CHUNKS_PER_BASE = 20_000;
    static final int MAX_ATTEMPTS = 3;
    static final String INVALID_FILE = "invalid_file";

    private static final int WORKERS = 2;
    private static final Duration STOP_LIMIT = Duration.ofSeconds(5);

    private final ObjectProvider<KnowledgeStore> stores;
    private final KnowledgeAvailability availability;
    private final Embeddings embeddings;
    private final int maxChunksPerBase;
    /** Started and not finished: what a normal stop gives the attempt back to. */
    private final Set<KnowledgeDocument> running = ConcurrentHashMap.newKeySet();
    private ExecutorService workers;
    private DocumentReader reader;
    private volatile boolean stopping;

    @Autowired
    public KnowledgeIndexer(ObjectProvider<KnowledgeStore> stores, KnowledgeAvailability availability, Embeddings embeddings) {
        this(stores, availability, embeddings, MAX_CHUNKS_PER_BASE);
    }

    KnowledgeIndexer(ObjectProvider<KnowledgeStore> stores, KnowledgeAvailability availability, Embeddings embeddings,
                     int maxChunksPerBase) {
        this.stores = stores;
        this.availability = availability;
        this.embeddings = embeddings;
        this.maxChunksPerBase = maxChunksPerBase;
    }

    /** Before the web server starts and after it stops, so no document arrives meanwhile. */
    @Override
    public int getPhase() {
        return 0;
    }

    @Override
    public synchronized void start() {
        if (!availability.available() || isRunning()) {
            return;
        }
        stopping = false;
        reader = new DocumentReader();
        workers = Executors.newFixedThreadPool(WORKERS, Thread.ofPlatform().daemon().name("knowledge-", 0).factory());
        try {
            for (KnowledgeDocument document : stores.getObject().documentsInProgress()) {
                if (document.waitsForText()) {
                    continue; // the TranscriptFetcher sends it here later
                }
                if (document.attempts() >= MAX_ATTEMPTS) {
                    log.warn("Document {} was interrupted {} times: not indexed again", document.fileId(), document.attempts());
                    stores.getObject().fail(document, LlmFailures.SERVER_ERROR, "The indexing was interrupted " + document.attempts()
                            + " times because the server stopped. The document may be too heavy for it; try again to restart the count.");
                } else {
                    submit(document);
                }
            }
        } catch (RuntimeException e) {
            log.warn("Could not resume the indexing of the documents: {}", e.getMessage());
        }
    }

    @Override
    public synchronized void stop() {
        if (!isRunning()) {
            return;
        }
        stopping = true;
        workers.shutdownNow();
        try {
            workers.awaitTermination(STOP_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        running.forEach(document -> {
            try {
                stores.getObject().giveBackAttempt(document);
            } catch (RuntimeException e) {
                log.warn("Could not give back the attempt of a document: {}", e.getMessage());
            }
        });
        running.clear();
        reader.close();
        workers = null;
    }

    @Override
    public synchronized boolean isRunning() {
        return workers != null;
    }

    /** Queues a document in progress. While the server stops, it waits for the next start. */
    public synchronized void submit(KnowledgeDocument document) {
        if (workers == null) {
            return;
        }
        try {
            workers.execute(() -> run(document));
        } catch (RejectedExecutionException e) {
            log.debug("Stopping: a document waits for the next start");
        }
    }

    private void run(KnowledgeDocument document) {
        KnowledgeStore store = stores.getObject();
        try {
            if (stopping || !store.startAttempt(document)) {
                return;
            }
            running.add(document);
            index(store, document);
        } catch (EmbeddingException e) {
            fail(store, document, LlmFailures.RATE_LIMIT.equals(e.getCode()) ? e.getCode() : LlmFailures.SERVER_ERROR, e.getMessage());
        } catch (MediaException e) {
            fail(store, document, INVALID_FILE, e.getMessage());
        } catch (RuntimeException | OutOfMemoryError e) {
            if (!stopping) {
                log.warn("The indexing of document {} failed", document.fileId(), e);
            }
            fail(store, document, LlmFailures.SERVER_ERROR, e instanceof OutOfMemoryError
                    ? "The document is too large for the memory of the server." : "The indexing failed. Try again.");
        }
    }

    private void index(KnowledgeStore store, KnowledgeDocument document) {
        KnowledgeBase base = store.base(document.baseId()).orElse(null);
        byte[] bytes = store.fileContent(document.fileId()).orElse(null);
        if (base == null || bytes == null) {
            running.remove(document);
            return;
        }
        DocumentReader.Content content = reader.read(document.mimeType(), bytes);
        List<Chunker.Piece> pieces = Chunker.split(content.pages(), document.chunkSize(), document.chunkOverlap());
        if (store.stats().getOrDefault(document.baseId(), KnowledgeStore.Stats.EMPTY).chunks() + pieces.size() > maxChunksPerBase) {
            throw full(); // before paying for the embeddings
        }
        List<float[]> vectors = embeddings.embed(base.embeddingModel(), pieces.stream().map(Chunker.Piece::text).toList(),
                Embeddings.Operation.INDEX, Embeddings.Scope.NONE);
        List<Chunk> chunks = new ArrayList<>(pieces.size());
        int tokens = 0;
        for (int i = 0; i < pieces.size(); i++) {
            if (vectors.get(i).length != base.dimensions()) {
                throw new EmbeddingException(LlmFailures.SERVER_ERROR, base.embeddingModel() + " answered with "
                        + vectors.get(i).length + " dimensions, and the base has " + base.dimensions() + ".");
            }
            chunks.add(new Chunk(pieces.get(i).page(), pieces.get(i).text(), vectors.get(i)));
            tokens += pieces.get(i).tokens();
        }
        if (store.complete(document, chunks, tokens, content.skippedPages(), maxChunksPerBase) == KnowledgeStore.Completion.BASE_FULL) {
            throw full();
        }
        running.remove(document);
    }

    private MediaException full() {
        return new MediaException("The base would have more than " + maxChunksPerBase + " chunks, the limit. "
                + "Remove documents or use another base.");
    }

    /** An error caused by the stop is not the document's: it stays in progress for the next start. */
    private void fail(KnowledgeStore store, KnowledgeDocument document, String code, String message) {
        if (stopping) {
            return;
        }
        try {
            store.fail(document, code, message);
        } catch (RuntimeException e) {
            log.warn("Could not mark document {} as failed: {}", document.fileId(), e.getMessage());
        }
        running.remove(document);
    }
}
