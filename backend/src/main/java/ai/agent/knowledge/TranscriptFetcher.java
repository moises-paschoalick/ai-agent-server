package ai.agent.knowledge;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.engine.LlmFailures;
import ai.agent.knowledge.ApifyTranscripts.Run;
import ai.agent.knowledge.ApifyTranscripts.Transcript;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Gets the text of the videos before their indexing, on threads of its own so that waiting does not hold the other
 * documents. The text is paid for: the id of the request is saved as soon as it exists and followed again after a
 * restart, and the text is saved before anything else can fail.
 */
@Slf4j
@Component
public class TranscriptFetcher implements SmartLifecycle {

    private static final int WORKERS = 2;
    private static final Duration STOP_LIMIT = Duration.ofSeconds(5);
    /** How many times the cost is read again after the end: Apify takes some seconds to tell it. */
    private static final int COST_READS = 8;
    private static final String OK = "ok";
    private static final String NO_LANGUAGE = "language_not_available";
    private static final String NO_CAPTIONS = "no_transcript";
    private static final Set<String> NOT_PUBLIC = Set.of("not_found", "unavailable", "age_restricted_or_private");

    private final ObjectProvider<KnowledgeStore> stores;
    private final KnowledgeAvailability availability;
    private final ApifyTranscripts apify;
    private final KnowledgeIndexer indexer;
    private final AuditLog audit;
    private final Duration poll;
    private final Duration limit;
    /** Files queued or being fetched: one in two bases is asked for once. Also the lock of what ends a fetch. */
    private final Set<String> fetching = new HashSet<>();
    private ExecutorService workers;
    private volatile boolean stopping;

    @Autowired
    public TranscriptFetcher(ObjectProvider<KnowledgeStore> stores, KnowledgeAvailability availability, ApifyTranscripts apify,
                             KnowledgeIndexer indexer, AuditLog audit) {
        this(stores, availability, apify, indexer, audit, Duration.ofSeconds(2), ApifyTranscripts.LIMIT);
    }

    TranscriptFetcher(ObjectProvider<KnowledgeStore> stores, KnowledgeAvailability availability, ApifyTranscripts apify,
                      KnowledgeIndexer indexer, AuditLog audit, Duration poll, Duration limit) {
        this.stores = stores;
        this.availability = availability;
        this.apify = apify;
        this.indexer = indexer;
        this.audit = audit;
        this.poll = poll;
        this.limit = limit;
    }

    /** The one of the indexer: whichever starts first, each finds its documents in the database. */
    @Override
    public int getPhase() {
        return indexer.getPhase();
    }

    @Override
    public synchronized void start() {
        if (!availability.available() || isRunning()) {
            return;
        }
        stopping = false;
        workers = Executors.newFixedThreadPool(WORKERS, Thread.ofPlatform().daemon().name("transcripts-", 0).factory());
        try {
            stores.getObject().documentsInProgress().stream().filter(KnowledgeDocument::waitsForText).forEach(this::submit);
        } catch (RuntimeException e) {
            log.warn("Could not resume the transcripts of the videos: {}", e.getMessage());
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
        workers = null;
        synchronized (fetching) {
            fetching.clear();
        }
    }

    @Override
    public synchronized boolean isRunning() {
        return workers != null;
    }

    /** Queues a document that waits for its text. While the server stops, it waits for the next start. */
    public synchronized void submit(KnowledgeDocument document) {
        if (workers == null) {
            return;
        }
        String fileId = document.fileId();
        synchronized (fetching) {
            if (!fetching.add(fileId)) {
                return;
            }
        }
        try {
            workers.execute(() -> run(fileId));
        } catch (RejectedExecutionException e) {
            log.debug("Stopping: a video waits for the next start");
        }
    }

    private void run(String fileId) {
        KnowledgeStore store = stores.getObject();
        Run charged = null;
        TranscriptException failure = null;
        try {
            charged = fetch(store, fileId);
        } catch (TranscriptException e) {
            failure = e;
        } catch (RuntimeException e) {
            if (!stopping) {
                log.warn("The transcript of file {} failed", fileId, e);
            }
            failure = new TranscriptException(LlmFailures.SERVER_ERROR, "The transcript could not be read. Try again.");
        }
        if (stopping) {
            if (charged != null) {
                record(fileId, charged, "success", null);
            }
            return; // what did not finish goes on in the next start
        }
        try {
            // A document added meanwhile was not queued, so it ends with the others here
            synchronized (fetching) {
                fetching.remove(fileId);
                for (KnowledgeDocument document : store.documentsInProgress()) {
                    if (!document.fileId().equals(fileId)) {
                        continue;
                    }
                    if (failure != null) {
                        store.fail(document, failure.getCode(), failure.getMessage());
                    } else if (!document.waitsForText()) {
                        indexer.submit(document);
                    }
                }
            }
        } catch (RuntimeException e) {
            log.warn("Could not finish the transcript of file {}: {}", fileId, e.getMessage());
        }
        if (charged != null) {
            record(fileId, withCost(charged), "success", null);
        }
    }

    /** The run that brought the text, already saved; null when there was nothing to do or the file was removed. */
    private Run fetch(KnowledgeStore store, String fileId) {
        KnowledgeFile file = store.file(fileId).orElse(null);
        if (file == null || !file.waitsForText()) {
            return null;
        }
        if (!apify.available()) {
            throw new TranscriptException(TranscriptException.TOKEN_REFUSED, "YouTube videos need APIFY_TOKEN, which is not set on the server.");
        }
        String language = file.video().language();
        Run run = file.video().runId() == null ? null : resume(store, file);
        if (run == null) {
            run = ask(store, file, language);
        }
        while (run != null) {
            run = follow(store, fileId, run);
            if (run == null) {
                return null;
            }
            Transcript transcript = read(store, fileId, run);
            if (transcript.status().equals(NO_LANGUAGE) && language != null) {
                record(fileId, run, "error", NO_LANGUAGE);
                language = null; // the video's own, as when none was asked for
                run = ask(store, file, null);
                continue;
            }
            byte[] text = transcript.text().replace("\0", "").strip().getBytes(StandardCharsets.UTF_8);
            if (!transcript.status().equals(OK) || text.length == 0) {
                throw ended(store, fileId, run, unavailable(transcript.status()));
            }
            store.saveText(fileId, name(transcript.title(), file), text);
            return run;
        }
        return null;
    }

    private Run resume(KnowledgeStore store, KnowledgeFile file) {
        try {
            return apify.run(file.video().runId());
        } catch (TranscriptException e) {
            if (TranscriptException.GONE.equals(e.getCode())) {
                store.saveRun(file.id(), null);
                return null;
            }
            throw e;
        }
    }

    /** A new request, waiting for a place when the plan is at its limit; null when the file was removed meanwhile. */
    private Run ask(KnowledgeStore store, KnowledgeFile file, String language) {
        long start = System.nanoTime();
        while (true) {
            try {
                Run run = apify.start(file.video().id(), language);
                if (!store.saveRun(file.id(), run.id())) {
                    abort(run);
                    record(file.id(), run, "cancelled", null);
                    return null;
                }
                return run;
            } catch (TranscriptException e) {
                if (!e.isPassing() || System.nanoTime() - start > limit.toNanos()) {
                    if (!stopping) {
                        record(file.id(), null, "error", e.getCode());
                    }
                    throw e;
                }
            }
            if (store.file(file.id()).isEmpty()) {
                return null;
            }
            pause();
        }
    }

    /** Until the run ends; null when the file was removed, which stops the run. */
    private Run follow(KnowledgeStore store, String fileId, Run started) {
        Run run = started;
        Instant deadline = started.startedAt().plus(limit);
        while (!run.finished()) {
            if (store.file(fileId).isEmpty()) {
                abort(run);
                record(fileId, run, "cancelled", null);
                return null;
            }
            if (Instant.now().isAfter(deadline)) {
                abort(run);
                throw ended(store, fileId, run, timedOut());
            }
            pause();
            try {
                run = apify.run(run.id());
            } catch (TranscriptException e) {
                if (!e.isPassing()) {
                    throw e;
                }
            }
        }
        return run;
    }

    private Transcript read(KnowledgeStore store, String fileId, Run run) {
        if (!run.status().equals("SUCCEEDED")) {
            throw ended(store, fileId, run, run.status().equals("TIMED-OUT") ? timedOut()
                    : new TranscriptException(LlmFailures.SERVER_ERROR, "The transcript service failed. Try again."));
        }
        for (int reads = 1; ; reads++) {
            try {
                return apify.transcript(run);
            } catch (TranscriptException e) {
                if (!e.isPassing() || reads == COST_READS) {
                    // The text may be there and paid for: the run stays saved, and a new attempt reads it again
                    throw e;
                }
                pause();
            }
        }
    }

    /** The run gave no text and never will: a new attempt makes another request. */
    private TranscriptException ended(KnowledgeStore store, String fileId, Run run, TranscriptException failure) {
        store.saveRun(fileId, null);
        record(fileId, run, "error", failure.getCode());
        return failure;
    }

    private static TranscriptException timedOut() {
        return new TranscriptException(LlmFailures.TIMEOUT, "The transcript took more than 5 minutes. Try again.");
    }

    private static TranscriptException unavailable(String status) {
        if (NOT_PUBLIC.contains(status)) {
            return new TranscriptException(TranscriptException.UNAVAILABLE, "YouTube does not show this video publicly: it was removed, "
                    + "or is private or restricted. Use Paste text to add what it says.");
        }
        if (status.equals(NO_CAPTIONS) || status.equals(NO_LANGUAGE) || status.equals(OK)) {
            return new TranscriptException(TranscriptException.UNAVAILABLE, "This video has no captions. Use Paste text to add what it says.");
        }
        return new TranscriptException(LlmFailures.SERVER_ERROR, "The transcript service could not read this video. Try again.");
    }

    private static String name(String title, KnowledgeFile file) {
        String name = title.replaceAll("\\p{Cntrl}", " ").strip();
        if (name.isEmpty()) {
            return file.name();
        }
        return name.length() <= KnowledgeService.MAX_FILE_NAME ? name
                : name.substring(0, name.offsetByCodePoints(0, name.codePointCount(0, KnowledgeService.MAX_FILE_NAME) - 1));
    }

    private void abort(Run run) {
        try {
            apify.abort(run.id());
        } catch (TranscriptException e) {
            log.warn("Could not stop a transcript request at Apify: {}", e.getMessage());
        }
    }

    private Run withCost(Run run) {
        Run last = run;
        for (int reads = 0; reads < COST_READS && last.cost().signum() == 0; reads++) {
            try {
                pause();
                last = apify.run(run.id());
            } catch (TranscriptException e) {
                if (!e.isPassing()) {
                    break;
                }
            }
        }
        return last;
    }

    /** One event per request, never with the title, the link or the text. {@code run} is null when Apify refused it. */
    private void record(String fileId, Run run, String outcome, String error) {
        Map<String, Object> detail = new HashMap<>(Map.of("file_id", fileId));
        BigDecimal cost = null;
        Long latency = null;
        if (run != null) {
            detail.put("apify_run_id", run.id());
            cost = run.cost();
            latency = Math.max(0, Duration.between(run.startedAt(), run.finishedAt() == null ? Instant.now() : run.finishedAt()).toMillis());
        }
        audit.record(AuditEvent.of(AuditEvent.TRANSCRIPT_CALL).withCall(null, latency, null, null, null).withOutcome(outcome, error)
                .withDetail(detail).withCost(cost, null, null));
    }

    private void pause() {
        try {
            Thread.sleep(poll);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TranscriptException(LlmFailures.SERVER_ERROR, "The request was interrupted.");
        }
    }
}
