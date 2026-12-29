package ai.agent.knowledge;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.persistence.PostgresKnowledgeStore;
import ai.agent.support.FakeApify;
import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

@Testcontainers(disabledWithoutDocker = true)
class TranscriptFetcherTest {

    private static final class FakeEmbeddings extends Embeddings {

        private volatile boolean failing;

        FakeEmbeddings() {
            super(null, null, null, "");
        }

        @Override
        public List<float[]> embed(String model, List<String> texts, Operation operation, Scope scope) {
            if (failing) {
                throw new EmbeddingException("server_error", "sem embeddings");
            }
            return texts.stream().map(t -> new float[]{1, t.length()}).toList();
        }
    }

    private final FakeApify apify = new FakeApify();
    private final FakeEmbeddings embeddings = new FakeEmbeddings();
    private final List<AuditEvent> events = new CopyOnWriteArrayList<>();
    private final AuditLog audit = mock(AuditLog.class);
    private KnowledgeStore store;
    private KnowledgeIndexer indexer;
    private TranscriptFetcher fetcher;

    @BeforeEach
    void open() {
        store = new PostgresKnowledgeStore(PostgresTestDatabase.fresh());
        store.createBase(new KnowledgeBase("vs_a", "Catálogo", null, "stub:m", 2, Map.of(), 1));
        store.createBase(new KnowledgeBase("vs_b", "Outra", null, "stub:m", 2, Map.of(), 1));
        doAnswer(call -> events.add(call.getArgument(0))).when(audit).record(any());
        start(Duration.ofSeconds(20));
    }

    @AfterEach
    void close() {
        stop();
        apify.close();
    }

    @Test
    void theCaptionsBecomeADocumentWithTheTitleAndTheCostIsAudited() {
        KnowledgeDocument done = settled(video("file-1", null));

        assertThat(done).extracting(KnowledgeDocument::status, KnowledgeDocument::name, KnowledgeDocument::sourceUrl)
                .containsExactly("completed", apify.title, "https://www.youtube.com/watch?v=n1nBkfJDyZA");
        assertThat(store.search(List.of("vs_a"), new float[]{1, 1}, 5)).extracting(KnowledgeStore.Match::fileName).containsOnly(apify.title);
        await().until(() -> !events.isEmpty());
        assertThat(events).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo("transcript_call");
            assertThat(e.outcome()).isEqualTo("success");
            assertThat(e.costUsd()).isEqualByComparingTo("0.00075");
            assertThat(e.latencyMs()).isNotNegative();
            assertThat(e.detail()).containsOnlyKeys("file_id", "apify_run_id");
            assertThat(e.toString()).doesNotContain("sofá").doesNotContain("n1nBkfJDyZA");
        });
    }

    @Test
    void aLanguageTheVideoHasNotGivesItsOwn() {
        KnowledgeDocument done = settled(video("file-1", "fr"));

        assertThat(done.status()).isEqualTo("completed");
        assertThat(apify.requests).hasSize(2);
        assertThat(apify.requests.get(0)).contains("\"languages\":[\"fr\"]");
        assertThat(apify.requests.get(1)).contains("\"languages\":[]");
    }

    @ParameterizedTest
    @CsvSource({"no_transcript, transcript_unavailable, no captions", "not_found, transcript_unavailable, publicly",
            "age_restricted_or_private, transcript_unavailable, publicly", "blocked, server_error, could not read"})
    void aVideoWithoutTextFailsWithTheReason(String status, String code, String message) {
        apify.videoStatus = status;
        KnowledgeDocument failed = settled(video("file-1", null));

        assertThat(failed).extracting(KnowledgeDocument::status, KnowledgeDocument::errorCode, KnowledgeDocument::chunks)
                .containsExactly("failed", code, 0);
        assertThat(failed.error()).contains(message);
        if (code.equals("transcript_unavailable")) {
            assertThat(failed.error()).contains("Paste text");
        }

        apify.videoStatus = "ok";
        assertThat(retried(failed).status()).isEqualTo("completed");
        assertThat(apify.requests).hasSize(2);
    }

    @Test
    void aFailedIndexingDoesNotAskForTheTextAgain() {
        embeddings.failing = true;
        KnowledgeDocument failed = settled(video("file-1", null));
        assertThat(failed.status()).isEqualTo("failed");
        assertThat(failed.name()).isEqualTo(apify.title);

        embeddings.failing = false;
        assertThat(retried(failed).status()).isEqualTo("completed");
        assertThat(apify.requests).hasSize(1);
    }

    @Test
    void aRestartFollowsTheSameRequest() {
        apify.hold = true;
        KnowledgeDocument document = video("file-1", null);
        await().until(() -> store.file("file-1").orElseThrow().video().runId() != null);
        stop();
        assertThat(find(document).status()).isEqualTo("in_progress");
        assertThat(apify.aborted).isEmpty();

        apify.hold = false;
        start(Duration.ofSeconds(20));
        assertThat(settled(document).status()).isEqualTo("completed");
        assertThat(apify.requests).hasSize(1);
    }

    @Test
    void whenTheTokenStopsWorkingTheTextAlreadyAskedForIsNotLost() {
        apify.hold = true;
        KnowledgeDocument document = video("file-1", null);
        await().until(() -> store.file("file-1").orElseThrow().video().runId() != null);
        apify.readFailure = 401;
        KnowledgeDocument failed = settled(document);
        assertThat(failed.errorCode()).isEqualTo("apify_token_refused");

        apify.readFailure = 0;
        apify.hold = false;
        assertThat(retried(failed).status()).isEqualTo("completed");
        assertThat(apify.requests).hasSize(1);
    }

    @Test
    void aFailureThatPassesIsWaitedFor() {
        apify.failures.addAll(List.of("402 " + FakeApify.error("concurrent-runs-limit-exceeded"), "429 " + FakeApify.error("rate-limit-exceeded")));
        assertThat(settled(video("file-1", null)).status()).isEqualTo("completed");
        assertThat(apify.requests).hasSize(3);
        await().until(() -> events.size() == 1);

        apify.failures.add("402 " + FakeApify.error("not-enough-usage-to-run-paid-actor"));
        KnowledgeDocument failed = settled(video("file-2", "vs_b", "arj7oStGLkU", null));
        assertThat(failed.errorCode()).isEqualTo("apify_no_credit");
        assertThat(events.getLast()).extracting(AuditEvent::outcome, AuditEvent::errorCode).containsExactly("error", "apify_no_credit");
    }

    @Test
    void afterTheLimitTheRequestIsStopped() {
        stop();
        start(Duration.ofMillis(300));
        apify.hold = true;
        KnowledgeDocument failed = settled(video("file-1", null));

        assertThat(failed.errorCode()).isEqualTo("timeout");
        assertThat(apify.aborted).containsExactly("run1");
        apify.hold = false;
        assertThat(retried(failed).status()).isEqualTo("completed");
        assertThat(apify.requests).hasSize(2);
    }

    @Test
    void removingTheDocumentOrTheBaseStopsTheRequest() {
        apify.hold = true;
        KnowledgeDocument one = video("file-1", null);
        KnowledgeDocument two = video("file-2", "vs_b", "arj7oStGLkU", null);
        await().until(() -> apify.requests.size() == 2);
        store.deleteDocument("vs_a", one.fileId());
        store.deleteUnusedPanelFile(one.fileId());
        store.deleteBase("vs_b");

        await().until(() -> apify.aborted.size() == 2);
        apify.hold = false;
        assertThat(store.document("vs_a", one.fileId())).isEmpty();
        assertThat(store.file(two.fileId())).isEmpty();
        await().until(() -> events.size() == 2);
        assertThat(events).extracting(AuditEvent::outcome).containsOnly("cancelled");
    }

    @Test
    void otherDocumentsAreIndexedWhileVideosWait() {
        apify.hold = true;
        for (int i = 0; i < 4; i++) {
            video("file-" + i, "vs_a", "abcdefghij" + i, null);
        }
        byte[] bytes = "Aberto das 9h às 18h".getBytes(StandardCharsets.UTF_8);
        store.createDocument("vs_a", new KnowledgeFile("file-t", "a.txt", "text/plain", bytes.length, "panel", 1), bytes, 600, 100);
        KnowledgeDocument text = store.document("vs_a", "file-t").orElseThrow();
        indexer.submit(text);

        assertThat(settled(text).status()).isEqualTo("completed");
        assertThat(store.stats().get("vs_a").inProgress()).isEqualTo(4);
    }

    @Test
    void aVideoInTwoBasesIsAskedForOnce() {
        apify.hold = true;
        KnowledgeDocument one = video("file-1", null);
        await().until(() -> apify.requests.size() == 1);
        store.addDocument("vs_b", "file-1", 600, 100, null, 1);
        KnowledgeDocument two = store.document("vs_b", "file-1").orElseThrow();
        fetcher.submit(two);
        apify.hold = false;

        assertThat(settled(one).status()).isEqualTo("completed");
        assertThat(settled(two).status()).isEqualTo("completed");
        assertThat(apify.requests).hasSize(1);
    }

    private KnowledgeDocument video(String fileId, String language) {
        return video(fileId, "vs_a", "n1nBkfJDyZA", language);
    }

    private KnowledgeDocument video(String fileId, String baseId, String videoId, String language) {
        YoutubeVideo video = new YoutubeVideo(videoId, language, null);
        assertThat(store.createVideo(baseId, new KnowledgeFile(fileId, video.provisionalName(), "text/plain", 0, "panel", 1, video), 600, 100))
                .isEmpty();
        KnowledgeDocument document = store.document(baseId, fileId).orElseThrow();
        assertThat(document.waitsForText()).isTrue();
        fetcher.submit(document);
        return document;
    }

    private KnowledgeDocument retried(KnowledgeDocument document) {
        assertThat(store.retry(document.baseId(), document.fileId())).isTrue();
        KnowledgeDocument again = find(document);
        if (again.waitsForText()) {
            fetcher.submit(again);
        } else {
            indexer.submit(again);
        }
        return settled(document);
    }

    private KnowledgeDocument settled(KnowledgeDocument document) {
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(20)).until(() -> !find(document).status().equals("in_progress"));
        return find(document);
    }

    private KnowledgeDocument find(KnowledgeDocument document) {
        return store.document(document.baseId(), document.fileId()).orElseThrow();
    }

    private void start(Duration limit) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("store", store);
        indexer = new KnowledgeIndexer(beans.getBeanProvider(KnowledgeStore.class), KnowledgeAvailability.ready(), embeddings, 100);
        fetcher = new TranscriptFetcher(beans.getBeanProvider(KnowledgeStore.class), KnowledgeAvailability.ready(),
                new ApifyTranscripts(apify.url(), FakeApify.TOKEN, Duration.ofSeconds(5)), indexer, audit, Duration.ofMillis(20), limit);
        indexer.start();
        fetcher.start();
    }

    private void stop() {
        fetcher.stop();
        indexer.stop();
    }
}
