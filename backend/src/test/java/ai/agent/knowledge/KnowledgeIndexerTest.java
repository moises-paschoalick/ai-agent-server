package ai.agent.knowledge;

import ai.agent.persistence.PostgresKnowledgeStore;
import ai.agent.support.Pdfs;
import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class KnowledgeIndexerTest {

    /** Vectors of 2 dimensions; {@code before} runs in each call, to fail or to wait. */
    private static final class FakeEmbeddings extends Embeddings {

        private volatile Runnable before = () -> {};

        FakeEmbeddings() {
            super(null, null, null, "");
        }

        @Override
        public List<float[]> embed(String model, List<String> texts, Operation operation, Scope scope) {
            before.run();
            return texts.stream().map(t -> new float[]{1, t.length()}).toList();
        }
    }

    private final FakeEmbeddings embeddings = new FakeEmbeddings();
    private final List<KnowledgeIndexer> indexers = new ArrayList<>();
    private KnowledgeStore store;

    @BeforeEach
    void open() {
        store = new PostgresKnowledgeStore(PostgresTestDatabase.fresh());
        store.createBase(new KnowledgeBase("vs_a", "Catálogo", null, "stub:m", 2, Map.of(), 1));
    }

    @AfterEach
    void close() {
        embeddings.before = () -> {};
        indexers.forEach(KnowledgeIndexer::stop);
    }

    @Test
    void indexesAPdfWithItsPages() {
        KnowledgeDocument done = index(add("catalogo.pdf", Pdfs.of("Preço do sofá", Pdfs.SCAN, "Prazo de troca")));

        assertThat(done.status()).isEqualTo("completed");
        assertThat(done).extracting(KnowledgeDocument::chunks, KnowledgeDocument::skippedPages, KnowledgeDocument::attempts)
                .containsExactly(2, 1, 0);
        assertThat(done.skippedPageNumbers()).containsExactly(2);
        assertThat(done.tokens()).isPositive();
        assertThat(store.search(List.of("vs_a"), new float[]{1, 14}, 5)).extracting(KnowledgeStore.Match::page).containsExactly(3, 1);
    }

    @Test
    void failuresSayWhyAndLeaveNoChunk() {
        assertFailed(add("scan.pdf", Pdfs.of(Pdfs.SCAN)), "invalid_file", "scanned");
        String[] pages = new String[620];
        java.util.Arrays.fill(pages, "Texto");
        assertFailed(add("longo.pdf", Pdfs.of(pages)), "invalid_file", "620 pages; the limit is 500");
        embeddings.before = () -> {
            throw new EmbeddingException("rate_limit_exceeded", "limite");
        };
        assertFailed(add("a.txt", utf8("texto")), "rate_limit_exceeded", "limite");
        embeddings.before = () -> {
            throw new EmbeddingException("timeout", "demorou");
        };
        KnowledgeDocument timedOut = add("b.txt", utf8("texto"));
        assertFailed(timedOut, "server_error", "demorou");
        assertThat(store.stats().get("vs_a").chunks()).isZero();

        embeddings.before = () -> {};
        assertThat(store.retry("vs_a", timedOut.fileId())).isTrue();
        assertThat(index(find(timedOut)).status()).isEqualTo("completed");
    }

    @Test
    void aFullBaseRefusesTheDocument() {
        KnowledgeIndexer indexer = started(2);
        KnowledgeDocument first = add("a.txt", utf8("um"));
        indexer.submit(first);
        await(() -> !find(first).status().equals("in_progress"));
        KnowledgeDocument second = add("b.pdf", Pdfs.of("um", "dois"));
        indexer.submit(second);
        await(() -> find(second).status().equals("failed"));
        assertThat(find(second).error()).contains("more than 2 chunks");
        assertThat(store.stats().get("vs_a").chunks()).isEqualTo(1);
    }

    @Test
    void aDocumentRemovedDuringTheIndexingIsDiscarded() throws Exception {
        KnowledgeDocument document = add("a.txt", utf8("texto"));
        CountDownLatch removed = new CountDownLatch(1);
        CountDownLatch embedding = new CountDownLatch(1);
        embeddings.before = () -> {
            embedding.countDown();
            wait(removed);
        };
        KnowledgeIndexer indexer = started(100);
        embedding.await();
        store.deleteDocument("vs_a", document.fileId());
        removed.countDown();
        KnowledgeDocument next = add("b.txt", utf8("outro"));
        indexer.submit(next);
        await(() -> find(next).status().equals("completed"));
        assertThat(store.search(List.of("vs_a"), new float[]{1, 1}, 5)).extracting(KnowledgeStore.Match::content).containsExactly("outro");
    }

    @Test
    void aRestartResumesAndANormalStopDoesNotCount() throws Exception {
        KnowledgeDocument document = add("a.txt", utf8("texto"));
        for (int i = 0; i < 4; i++) {
            CountDownLatch embedding = new CountDownLatch(1);
            embeddings.before = () -> {
                embedding.countDown();
                wait(new CountDownLatch(1));
            };
            KnowledgeIndexer indexer = started(100);
            embedding.await();
            assertThat(find(document).attempts()).isEqualTo(1);
            indexer.stop();
            assertThat(find(document)).extracting(KnowledgeDocument::status, KnowledgeDocument::attempts).containsExactly("in_progress", 0);
        }
        embeddings.before = () -> {};
        started(100);
        await(() -> find(document).status().equals("completed"));
    }

    @Test
    void theThirdCrashFailsTheDocumentAndTheOthersGoOn() {
        KnowledgeDocument heavy = add("pesado.txt", utf8("texto"));
        KnowledgeDocument twice = add("dois.txt", utf8("texto"));
        for (int i = 0; i < 3; i++) {
            store.startAttempt(heavy); // the process died: nothing gave the attempt back
        }
        store.startAttempt(twice);
        store.startAttempt(twice);

        started(100);

        await(() -> find(twice).status().equals("completed"));
        assertThat(find(heavy).status()).isEqualTo("failed");
        assertThat(find(heavy).error()).contains("interrupted 3 times");
        store.retry("vs_a", heavy.fileId());
        assertThat(index(find(heavy)).status()).isEqualTo("completed");
    }

    @Test
    void withoutTheBasesItDoesNotStart() {
        KnowledgeIndexer indexer = new KnowledgeIndexer(new StaticListableBeanFactory().getBeanProvider(KnowledgeStore.class),
                KnowledgeAvailability.memoryStore(), embeddings);
        indexer.start();
        assertThat(indexer.isRunning()).isFalse();
        indexer.stop();
    }

    private void assertFailed(KnowledgeDocument document, String code, String message) {
        KnowledgeDocument failed = index(document);
        assertThat(failed.status()).isEqualTo("failed");
        assertThat(failed.errorCode()).isEqualTo(code);
        assertThat(failed.error()).contains(message);
    }

    private KnowledgeDocument index(KnowledgeDocument document) {
        KnowledgeIndexer indexer = started(100);
        await(() -> !find(document).status().equals("in_progress"));
        indexer.stop();
        return find(document);
    }

    private KnowledgeIndexer started(int maxChunks) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("store", store);
        KnowledgeIndexer indexer = new KnowledgeIndexer(beans.getBeanProvider(KnowledgeStore.class), KnowledgeAvailability.ready(),
                embeddings, maxChunks);
        indexers.add(indexer);
        indexer.start();
        return indexer;
    }

    private KnowledgeDocument find(KnowledgeDocument document) {
        return store.document(document.baseId(), document.fileId()).orElseThrow();
    }

    private KnowledgeDocument add(String name, byte[] bytes) {
        String id = "file-" + name;
        store.createFile(new KnowledgeFile(id, name, DocumentReader.mimeType(name, bytes), bytes.length, KnowledgeFile.PANEL, 1), bytes);
        store.addDocument("vs_a", id, 600, 100, null, 1);
        return store.document("vs_a", id).orElseThrow();
    }

    private static void wait(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new EmbeddingException("server_error", "interrupted");
        }
    }

    private static void await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("timed out").isLessThan(deadline);
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
