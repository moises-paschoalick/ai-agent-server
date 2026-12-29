package ai.agent.api.v1;

import ai.agent.audit.AuditEvent;
import ai.agent.support.Pdfs;
import ai.agent.support.StubEmbeddingModel;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /knowledge-bases: bases, documents, the limit of chunks and the audit trail. */
class KnowledgeBasesApiTest extends KnowledgeApi {

    @LocalServerPort
    private int port;

    /** About {@code chunks} chunks of the default size. */
    private static String longText(int chunks) {
        return "Produto numerado do catálogo da loja. ".repeat(chunks * 60);
    }

    @Test
    void baseIsCreatedListedAndEdited() throws Exception {
        String id = read(post("/knowledge-bases", "{\"name\":\"Catálogo\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(matchesPattern(ID.formatted("vs_"))))
                .andExpect(jsonPath("$.embedding_model").value("stub:embed"))
                .andExpect(jsonPath("$.documents.total").value(0)).andExpect(jsonPath("$.chunks").value(0))
                .andExpect(jsonPath("$.assistants", hasSize(0))), "$.id");

        post("/knowledge-bases", "{\"name\":\"catálogo\"}").andExpect(status().isConflict());
        patch("/knowledge-bases/" + id, "{\"description\":\"Preços e produtos\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Preços e produtos")).andExpect(jsonPath("$.name").value("Catálogo"));
        patch("/knowledge-bases/" + id, "{\"name\":\"Catálogo\",\"description\":\"\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.description").isEmpty());
        get("/knowledge-bases").andExpect(jsonPath("$.data", hasSize(1))).andExpect(jsonPath("$.data[0].id").value(id));
        get("/knowledge-bases/status").andExpect(jsonPath("$.max_chunks_per_assistant").value(40));
        get("/knowledge-bases/vs_nenhuma").andExpect(status().isNotFound());
    }

    @Test
    void invalidBasesAreRefused() throws Exception {
        post("/knowledge-bases", "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.param").value("name"));
        post("/knowledge-bases", "{\"name\":\"" + "a".repeat(101) + "\"}").andExpect(status().isBadRequest());
        post("/knowledge-bases", "{\"name\":\"a\",\"description\":\"" + "b".repeat(501) + "\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("description"));
        post("/knowledge-bases", "{\"name\":\"a\",\"embedding_model\":\"anthropic:claude-sonnet-5-6\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("embedding_model"))
                .andExpect(jsonPath("$.error.message").value(containsString("embeddings")));
        String id = base("Catálogo");
        patch("/knowledge-bases/" + id, "{\"embedding_model\":\"stub:outro\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("embedding_model"));
        get("/knowledge-bases/" + id).andExpect(jsonPath("$.embedding_model").value("stub:embed"));
    }

    @Test
    void deletingABaseTakesItOutOfTheAssistants() throws Exception {
        String catalog = base("Catálogo");
        String policies = base("Políticas");
        indexed(catalog, "precos.txt", "Camiseta azul custa 50 reais");
        String fromV1 = file("faq.md", utf8("Perguntas frequentes"));
        post("/v1/vector_stores/" + catalog + "/files", "{\"file_id\":\"" + fromV1 + "\"}").andExpect(status().isOk());
        String shop = assistant("Loja", catalog, policies);
        get("/knowledge-bases/" + catalog).andExpect(jsonPath("$.assistants[0].name").value("Loja"));

        delete("/knowledge-bases/" + catalog).andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(true));

        get("/knowledge-bases/" + catalog).andExpect(status().isNotFound());
        get("/v1/assistants/" + shop).andExpect(jsonPath("$.tool_resources.file_search.vector_store_ids", hasSize(1)))
                .andExpect(jsonPath("$.tool_resources.file_search.vector_store_ids[0]").value(policies))
                .andExpect(jsonPath("$.tools[0].type").value("file_search"));
        get("/v1/files").andExpect(jsonPath("$.data", hasSize(1))).andExpect(jsonPath("$.data[0].id").value(fromV1));
    }

    @Test
    void documentsAreIndexedListedAndRemoved() throws Exception {
        String id = base("Catálogo");
        String documents = "/knowledge-bases/" + id + "/documents";
        String pdf = read(upload(documents, "C:\\fakepath\\catalogo.pdf", Pdfs.of("Camiseta azul custa 50 reais", Pdfs.SCAN), null)
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").value(matchesPattern(ID.formatted("file-"))))
                .andExpect(jsonPath("$.name").value("catalogo.pdf")).andExpect(jsonPath("$.status").value("in_progress")), "$.id");
        post(documents, "{\"name\":\"Horários v2.1\",\"text\":\"Aberto das 9h às 18h\"}").andExpect(status().isAccepted());
        settled(id);

        get(documents).andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[?(@.id=='" + pdf + "')].status").value("completed"))
                .andExpect(jsonPath("$.data[?(@.id=='" + pdf + "')].skipped_pages").value(1))
                .andExpect(jsonPath("$.data[?(@.id=='" + pdf + "')].skipped_page_numbers[0]").value(2))
                .andExpect(jsonPath("$.data[?(@.name=='Horários v2.1')].chunks").value(1));
        get("/knowledge-bases/" + id).andExpect(jsonPath("$.documents.completed").value(2)).andExpect(jsonPath("$.chunks").value(2));
        post(documents + "/" + pdf + "/retry", null).andExpect(status().isConflict());

        delete(documents + "/" + pdf).andExpect(status().isOk());
        delete(documents + "/" + pdf).andExpect(status().isNotFound());
        get("/v1/files/" + pdf).andExpect(status().isNotFound());
        post("/v1/vector_stores/" + id + "/search", "{\"query\":\"camiseta azul\"}")
                .andExpect(jsonPath("$.data[*].filename").value(not(org.hamcrest.Matchers.hasItem("catalogo.pdf"))));
    }

    @Test
    void whatIsNotADocumentIsRefused() throws Exception {
        String id = base("Catálogo");
        String documents = "/knowledge-bases/" + id + "/documents";
        upload(documents, "catalogo.pdf", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0, 1}, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("file"));
        post(documents, "{\"name\":\"Vazio\",\"text\":\"  \"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.param").value("text"));
        post(documents, "{\"text\":\"Sem nome\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.param").value("name"));
        upload("/knowledge-bases/vs_nenhuma/documents", "a.txt", utf8("texto"), null).andExpect(status().isNotFound());
        upload(documents, "grande.txt", new byte[20 * 1024 * 1024 + 1], null).andExpect(status().isContentTooLarge());
        get(documents).andExpect(jsonPath("$.data", hasSize(0)));
        assertThat(database.jdbc().sql("SELECT count(*) FROM knowledge_files").query(Integer.class).single()).isZero();
    }

    @Test
    void videosNeedTheTokenOfApify() throws Exception {
        String documents = "/knowledge-bases/" + base("Catálogo") + "/documents";
        post(documents, "{\"youtube_url\":\"https://youtu.be/n1nBkfJDyZA\"}").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("youtube_unavailable"))
                .andExpect(jsonPath("$.error.message").value(containsString("APIFY_TOKEN")));
        get(documents).andExpect(jsonPath("$.data", hasSize(0)));
        get("/knowledge-bases/status").andExpect(jsonPath("$.youtube_available").value(false));
    }

    @Test
    void aFileOverTheLimitGetsA413OverHttp() throws Exception {
        String id = base("Catálogo");
        String head = "--x\r\nContent-Disposition: form-data; name=\"file\"; filename=\"grande.txt\"\r\n\r\n";
        byte[] body = utf8(head + "a".repeat(24 * 1024 * 1024) + "\r\n--x--\r\n");
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response = client.send(HttpRequest.newBuilder(
                            URI.create("http://localhost:" + port + "/knowledge-bases/" + id + "/documents"))
                    .header("Authorization", "Bearer test-api-key-0123456789abcdef")
                    .header("Content-Type", "multipart/form-data; boundary=x")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(413);
            assertThat(response.body()).contains("\"file_too_large\"").contains("20 MB");
        }
    }

    @Test
    void aFailedDocumentIsTriedAgainWithoutANewUpload() throws Exception {
        String id = base("Catálogo");
        String documents = "/knowledge-bases/" + id + "/documents";
        StubEmbeddingModel.failing(true);
        String document = indexed(id, "precos.txt", "Camiseta azul custa 50 reais");
        get(documents).andExpect(jsonPath("$.data[0].status").value("failed")).andExpect(jsonPath("$.data[0].error").isNotEmpty())
                .andExpect(jsonPath("$.data[0].error").value(not(containsString("secret-of-the-provider"))));

        StubEmbeddingModel.failing(false);
        post(documents + "/" + document + "/retry", null).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("in_progress"));
        settled(id);
        get(documents).andExpect(jsonPath("$.data[0].status").value("completed")).andExpect(jsonPath("$.data[0].error").isEmpty());
    }

    @Test
    void aSharedBaseMayGrowPastTheLimitButNotBeLinkedPastIt() throws Exception {
        String policies = base("Políticas");
        String catalog = base("Catálogo");
        indexed(catalog, "catalogo.txt", longText(25));
        String internal = assistant("Interno", policies, catalog);
        indexed(policies, "politicas.txt", longText(25));
        indexed(policies, "ultimo.txt", "Garantia estendida somente mediante nota fiscal");

        int chunks = read(get("/knowledge-bases/" + policies).andExpect(jsonPath("$.documents.completed").value(2))
                .andExpect(jsonPath("$.assistants[0].id").value(internal))
                .andExpect(jsonPath("$.assistants[0].over_limit").value(true)), "$.assistants[0].chunks");
        assertThat(chunks).isGreaterThan(40);

        createAssistant("Outro", "{\"type\":\"file_search\"}", policies, catalog).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("tool_resources.file_search.vector_store_ids"))
                .andExpect(jsonPath("$.error.message").value(containsString(chunks + " chunks")))
                .andExpect(jsonPath("$.error.message").value(containsString("40")));
        String both = "{\"tool_resources\":{\"file_search\":{\"vector_store_ids\":" + ids(policies, catalog) + "}}}";
        post("/v1/assistants/" + internal, both).andExpect(status().isOk());
        post("/v1/assistants/" + internal, "{\"instructions\":\"Seja breve\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.tool_resources.file_search.vector_store_ids", hasSize(2)));
        post("/v1/vector_stores/" + policies + "/search", "{\"query\":\"garantia estendida mediante nota fiscal\"}")
                .andExpect(jsonPath("$.data[0].filename").value("ultimo.txt"));
    }

    @Test
    void theAuditTrailHasNoNamesNorContent() throws Exception {
        String id = base("Salários");
        String document = indexed(id, "salario-ana.txt", "Ana recebe 9000");
        patch("/knowledge-bases/" + id, "{\"description\":\"Folha da Ana\"}").andExpect(status().isOk());
        delete("/knowledge-bases/" + id + "/documents/" + document).andExpect(status().isOk());
        delete("/knowledge-bases/" + id).andExpect(status().isOk());

        assertThat(events()).extracting(AuditEvent::type).contains("knowledge_base_created", "knowledge_document_added",
                "knowledge_base_updated", "knowledge_document_removed", "knowledge_base_deleted", AuditEvent.EMBEDDING_CALL);
        assertThat(events().toString()).contains(id, document).doesNotContainIgnoringCase("ana.txt").doesNotContain("da Ana").doesNotContain("Ana recebe")
                .doesNotContain("Salários").doesNotContain("9000");
    }
}
