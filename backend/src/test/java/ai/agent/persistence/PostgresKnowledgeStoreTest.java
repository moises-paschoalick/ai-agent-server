package ai.agent.persistence;

import ai.agent.knowledge.KnowledgeBase;
import ai.agent.knowledge.KnowledgeDocument;
import ai.agent.knowledge.KnowledgeFile;
import ai.agent.knowledge.KnowledgeStore.Chunk;
import ai.agent.knowledge.KnowledgeStore.Completion;
import ai.agent.knowledge.KnowledgeStore.Match;
import ai.agent.knowledge.KnowledgeStore.Stats;
import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@Testcontainers(disabledWithoutDocker = true)
class PostgresKnowledgeStoreTest {

    private PostgresDatabase database;
    private PostgresKnowledgeStore store;

    @BeforeEach
    void open() {
        database = PostgresTestDatabase.fresh();
        store = new PostgresKnowledgeStore(database);
        store.createBase(base("vs_a", "Catálogo"));
        store.createBase(base("vs_b", "Políticas"));
    }

    @Test
    void searchOrdersByScoreAndSeesOnlyTheGivenBases() {
        index("vs_a", "file-1", chunk(1, "igual", 1, 0), chunk(2, "perto", 1, 1), chunk(null, "oposto", -1, 0));
        index("vs_b", "file-2", chunk(4, "outra base", 1, 0.1f));

        List<Match> one = store.search(List.of("vs_a"), new float[]{1, 0}, 5);
        assertThat(one).extracting(Match::content).containsExactly("igual", "perto", "oposto");
        assertThat(one.get(0).score()).isCloseTo(1, within(0.0001));
        assertThat(one.get(1).score()).isCloseTo(0.7071, within(0.001));
        assertThat(one.get(2).score()).isZero();
        assertThat(one.get(2).page()).isNull();

        List<Match> both = store.search(List.of("vs_a", "vs_b"), new float[]{1, 0}, 2);
        assertThat(both).extracting(Match::content).containsExactly("igual", "outra base");
        assertThat(both.get(1)).extracting(Match::fileName, Match::page, Match::fileId).containsExactly("file-2.pdf", 4, "file-2");
        assertThat(store.search(List.of(), new float[]{1, 0}, 5)).isEmpty();
    }

    @Test
    void keepsAnyNumberOfDimensions() {
        for (int dimensions : new int[]{3072, 4096}) {
            float[] vector = new float[dimensions];
            Arrays.fill(vector, 0.123f);
            String id = "vs_" + dimensions;
            store.createBase(base(id, id));
            index(id, "file-" + dimensions, new Chunk(null, "texto ".repeat(1000), vector));
            assertThat(store.search(List.of(id), vector, 1).getFirst().score()).isCloseTo(1, within(0.001));
        }
    }

    @Test
    void removingTheDocumentTheFileOrTheBaseRemovesTheChunks() {
        index("vs_a", "file-1", chunk(1, "um", 1, 0));
        index("vs_a", "file-2", chunk(1, "dois", 1, 0));
        index("vs_a", "file-3", chunk(1, "tres", 1, 0));
        index("vs_b", "file-3", chunk(1, "tres", 1, 0));

        assertThat(store.deleteDocument("vs_a", "file-1")).isTrue();
        assertThat(store.file("file-1")).isPresent();
        store.deleteUnusedPanelFile("file-1");
        assertThat(store.file("file-1")).isEmpty();
        assertThat(store.deleteFile("file-2")).isTrue();
        assertThat(store.search(List.of("vs_a"), new float[]{1, 0}, 5)).extracting(Match::content).containsExactly("tres");

        assertThat(store.deleteBase("vs_a")).isTrue();
        assertThat(store.file("file-3")).isPresent();
        assertThat(store.search(List.of("vs_a", "vs_b"), new float[]{1, 0}, 5)).hasSize(1);
        assertThat(store.deleteBase("vs_b")).isTrue();
        assertThat(store.file("file-3")).isEmpty();
        assertThat(database.jdbc().sql("SELECT count(*) FROM knowledge_chunks").query(Long.class).single()).isZero();
        assertThat(store.deleteBase("vs_b")).isFalse();
    }

    @Test
    void theFilesOfV1StayWithoutABase() {
        store.createFile(new KnowledgeFile("file-v1", "faq.md", "text/markdown", 3, KnowledgeFile.V1, 1), new byte[]{1, 2, 3});
        store.addDocument("vs_a", "file-v1", 600, 100, null, 1);

        store.deleteBase("vs_a");
        store.deleteUnusedPanelFile("file-v1");

        assertThat(store.files()).extracting(KnowledgeFile::name).containsExactly("faq.md");
        assertThat(store.fileContent("file-v1")).hasValue(new byte[]{1, 2, 3});
    }

    @Test
    void completingIsAllOrNothing() {
        KnowledgeDocument document = add("vs_a", "file-1");
        List<Chunk> three = IntStream.range(0, 3).mapToObj(i -> chunk(null, "t" + i, 1, i)).toList();

        assertThat(store.complete(document, three, 30, List.of(), 2)).isEqualTo(Completion.BASE_FULL);
        assertThat(store.document("vs_a", "file-1").orElseThrow().status()).isEqualTo("in_progress");
        assertThat(store.complete(document, three, 30, List.of(7), 3)).isEqualTo(Completion.DONE);
        assertThat(store.document("vs_a", "file-1").orElseThrow())
                .extracting(KnowledgeDocument::status, KnowledgeDocument::chunks, KnowledgeDocument::tokens, KnowledgeDocument::skippedPages)
                .containsExactly("completed", 3, 30, 1);
        assertThat(store.document("vs_a", "file-1").orElseThrow().skippedPageNumbers()).containsExactly(7);
        assertThat(store.stats()).containsOnly(Map.entry("vs_a", new Stats(1, 0, 0, 3, 1)));
        assertThat(store.complete(add("vs_a", "file-2"), three, 30, List.of(), 5)).isEqualTo(Completion.BASE_FULL);
    }

    @Test
    void theResultOfARemovedDocumentIsDiscarded() {
        KnowledgeDocument removed = add("vs_a", "file-1");
        store.deleteDocument("vs_a", "file-1");
        // Added again during the old indexing: it is another document
        store.addDocument("vs_a", "file-1", 200, 50, null, 2);

        assertThat(store.complete(removed, List.of(chunk(1, "velho", 1, 0)), 1, List.of(), 100)).isEqualTo(Completion.GONE);
        store.fail(removed, "server_error", "x");
        assertThat(store.startAttempt(removed)).isFalse();
        assertThat(store.document("vs_a", "file-1").orElseThrow().status()).isEqualTo("in_progress");
        assertThat(store.search(List.of("vs_a"), new float[]{1, 0}, 5)).isEmpty();
    }

    @Test
    void countsAttemptsUntilTheRetry() {
        KnowledgeDocument document = add("vs_a", "file-1");
        store.startAttempt(document);
        store.startAttempt(document);
        store.giveBackAttempt(document);
        assertThat(store.documentsInProgress()).extracting(KnowledgeDocument::attempts).containsExactly(1);
        assertThat(store.retry("vs_a", "file-1")).isFalse();

        store.fail(document, "invalid_file", "sem texto");
        assertThat(store.document("vs_a", "file-1").orElseThrow()).extracting(KnowledgeDocument::status,
                KnowledgeDocument::errorCode, KnowledgeDocument::error).containsExactly("failed", "invalid_file", "sem texto");
        assertThat(store.retry("vs_a", "file-1")).isTrue();
        assertThat(store.document("vs_a", "file-1").orElseThrow()).extracting(KnowledgeDocument::status,
                KnowledgeDocument::error, KnowledgeDocument::attempts).containsExactly("in_progress", null, 0);
    }

    @Test
    void keepsAndEditsTheBase() {
        KnowledgeBase base = new KnowledgeBase("vs_c", "FAQ", null, "openai:m", 3, Map.of("origem", "site"), 7);
        store.createBase(base);
        assertThat(store.base("vs_c")).hasValue(base);

        store.updateBase(new KnowledgeBase("vs_c", "FAQ 2", "Dúvidas", "ignored", 9, Map.of(), 9));
        assertThat(store.base("vs_c")).hasValue(new KnowledgeBase("vs_c", "FAQ 2", "Dúvidas", "openai:m", 3, Map.of(), 7));
        assertThat(store.bases()).extracting(KnowledgeBase::id).containsExactly("vs_a", "vs_b", "vs_c");
        assertThat(store.addDocument("vs_c", add("vs_a", "file-1").fileId(), 600, 100, null, 1)).isTrue();
        assertThat(store.addDocument("vs_c", "file-1", 600, 100, null, 1)).isFalse();
    }

    private static KnowledgeBase base(String id, String name) {
        return new KnowledgeBase(id, name, null, "stub:m", 2, Map.of(), 1);
    }

    private static Chunk chunk(Integer page, String content, float x, float y) {
        return new Chunk(page, content, new float[]{x, y});
    }

    private KnowledgeDocument add(String baseId, String fileId) {
        if (store.file(fileId).isEmpty()) {
            store.createFile(new KnowledgeFile(fileId, fileId + ".pdf", "application/pdf", 1, KnowledgeFile.PANEL, 1), new byte[]{1});
        }
        assertThat(store.addDocument(baseId, fileId, 600, 100, null, 1)).isTrue();
        return store.document(baseId, fileId).orElseThrow();
    }

    private void index(String baseId, String fileId, Chunk... chunks) {
        assertThat(store.complete(add(baseId, fileId), List.of(chunks), 10, List.of(), 100)).isEqualTo(Completion.DONE);
    }
}
