package ai.agent.api.v1;

import ai.agent.support.Pdfs;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static ai.agent.support.ContractValidator.assertList;
import static ai.agent.support.ContractValidator.assertMatches;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /v1/files and /v1/vector_stores against the objects of the OpenAI documentation (src/test/resources/contract). */
class VectorStoresApiTest extends KnowledgeApi {

    private String store(String json) throws Exception {
        return read(post("/v1/vector_stores", json).andExpect(status().isOk()), "$.id");
    }

    private ResultActions attach(String store, String file) throws Exception {
        return post("/v1/vector_stores/" + store + "/files", "{\"file_id\":\"" + file + "\"}");
    }

    @Test
    void filesAreSentReadAndDeleted() throws Exception {
        String created = body(upload("/v1/files", "faq.md", utf8("# Troca\nTrinta dias"), "assistants").andExpect(status().isOk()));
        assertMatches("file", created);
        String id = com.jayway.jsonpath.JsonPath.read(created, "$.id");
        get("/v1/files/" + id).andExpect(jsonPath("$.filename").value("faq.md")).andExpect(jsonPath("$.bytes").value(19));
        get("/v1/files/" + id + "/content").andExpect(status().isOk()).andExpect(content().bytes(utf8("# Troca\nTrinta dias")))
                .andExpect(header().string("Content-Disposition", containsString("attachment")));
        String second = file("b.txt", utf8("outro"));
        assertList("file", body(get("/v1/files")));
        get("/v1/files?order=asc&limit=1").andExpect(jsonPath("$.data[0].id").value(id)).andExpect(jsonPath("$.has_more").value(true));
        get("/v1/files?order=asc&after=" + id).andExpect(jsonPath("$.data[0].id").value(second));
        get("/v1/files?purpose=batch").andExpect(jsonPath("$.data", hasSize(0)));

        upload("/v1/files", "a.txt", utf8("a"), "fine-tune").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.param").value("purpose"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/v1/files").param("purpose", "assistants"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.param").value("file"));

        String one = store("{\"file_ids\":[\"" + id + "\"]}");
        String two = store("{\"file_ids\":[\"" + id + "\"]}");
        settled(one);
        settled(two);
        assertMatches("file-deleted", body(delete("/v1/files/" + id)));
        for (String store : List.of(one, two)) {
            get("/v1/vector_stores/" + store).andExpect(jsonPath("$.file_counts.total").value(0));
            post("/v1/vector_stores/" + store + "/search", "{\"query\":\"troca\"}").andExpect(jsonPath("$.data", hasSize(0)));
        }
        get("/v1/files/" + id).andExpect(status().isNotFound());
    }

    @Test
    void vectorStoresAreTheKnowledgeBases() throws Exception {
        String file = file("faq.md", utf8("Prazo de troca: trinta dias"));
        String other = file("b.txt", utf8("Entrega gratis"));
        String created = body(post("/v1/vector_stores", "{\"name\":\"FAQ\",\"metadata\":{\"time\":\"loja\"},\"expires_after\":{\"anchor\":\"last_active_at\",\"days\":1},"
                + "\"file_ids\":[\"" + file + "\",\"" + other + "\"]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.file_counts.total").value(2)).andExpect(jsonPath("$.expires_after").isEmpty()));
        assertMatches("vector_store", created);
        String id = com.jayway.jsonpath.JsonPath.read(created, "$.id");
        get("/knowledge-bases/" + id).andExpect(jsonPath("$.name").value("FAQ"));
        settled(id);
        get("/v1/vector_stores/" + id).andExpect(jsonPath("$.status").value("completed")).andExpect(jsonPath("$.file_counts.completed").value(2));

        String unnamed = store("{}");
        get("/v1/vector_stores/" + unnamed).andExpect(jsonPath("$.name").value(unnamed)).andExpect(jsonPath("$.status").value("completed"));
        store("{\"name\":\"FAQ\"}");
        assertList("vector_store", body(get("/v1/vector_stores")));
        post("/v1/vector_stores/" + id, "{\"name\":\"Ajuda\"}").andExpect(jsonPath("$.name").value("Ajuda"))
                .andExpect(jsonPath("$.metadata.time").value("loja"));

        String assistant = assistant("Loja", id);
        assertMatches("vector_store-deleted", body(delete("/v1/vector_stores/" + id)));
        get("/v1/assistants/" + assistant).andExpect(jsonPath("$.tool_resources").isEmpty());
        get("/v1/files").andExpect(jsonPath("$.data", hasSize(2)));
    }

    @Test
    void anUnknownFileCreatesNothing() throws Exception {
        post("/v1/vector_stores", "{\"file_ids\":[\"file-nenhum\"]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("file_id"));
        get("/v1/vector_stores").andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    void filesOfAVectorStore() throws Exception {
        String store = store("{}");
        String good = file("faq.md", utf8("Prazo de troca"));
        String scan = file("scan.pdf", Pdfs.of(Pdfs.SCAN));
        assertMatches("vector_store_file", body(attach(store, good).andExpect(status().isOk())));
        attach(store, scan);
        settled(store);
        attach(store, good).andExpect(jsonPath("$.status").value("completed"));

        String failed = body(get("/v1/vector_stores/" + store + "/files/" + scan).andExpect(jsonPath("$.status").value("failed"))
                .andExpect(jsonPath("$.last_error.code").value("invalid_file")).andExpect(jsonPath("$.last_error.message").isNotEmpty()));
        assertMatches("vector_store_file", failed);
        assertList("vector_store_file", body(get("/v1/vector_stores/" + store + "/files")));
        get("/v1/vector_stores/" + store + "/files?filter=failed").andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(scan));
        get("/v1/vector_stores/" + store + "/files?filter=x").andExpect(status().isBadRequest());

        assertMatches("vector_store_file-deleted", body(delete("/v1/vector_stores/" + store + "/files/" + good)));
        get("/v1/files/" + good).andExpect(status().isOk());
    }

    @Test
    void batches() throws Exception {
        String store = store("{}");
        String[] files = {file("a.txt", utf8("um")), file("b.txt", utf8("dois")), file("c.txt", utf8("tres"))};
        attach(store, files[0]);
        String created = body(post("/v1/vector_stores/" + store + "/file_batches", "{\"file_ids\":" + ids(files) + "}").andExpect(status().isOk()));
        assertMatches("vector_store_file_batch", created);
        String path = "/v1/vector_stores/" + store + "/file_batches/" + com.jayway.jsonpath.JsonPath.read(created, "$.id");
        settled(store);
        get(path).andExpect(jsonPath("$.status").value("completed")).andExpect(jsonPath("$.file_counts.completed").value(3));
        assertList("vector_store_file", body(get(path + "/files")));
        post(path + "/cancel", null).andExpect(status().isNotFound());
        post("/v1/vector_stores/" + store + "/file_batches", "{\"file_ids\":" + ids(java.util.Collections.nCopies(101, "file-a").toArray(String[]::new)) + "}")
                .andExpect(status().isBadRequest());
        post("/v1/vector_stores/" + store + "/file_batches", "{}").andExpect(status().isBadRequest());
    }

    @Test
    void chunkingStrategy() throws Exception {
        String store = store("{}");
        String file = file("a.txt", utf8("um"));
        String path = "/v1/vector_stores/" + store + "/files";
        String body = "{\"file_id\":\"" + file + "\",\"chunking_strategy\":{\"type\":\"static\",\"static\":{\"max_chunk_size_tokens\":%d,\"chunk_overlap_tokens\":%d}}}";
        for (int[] invalid : new int[][]{{400, 300}, {99, 0}, {4097, 0}}) {
            post(path, body.formatted(invalid[0], invalid[1])).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.param").value("chunking_strategy"));
        }
        post(path, body.formatted(400, 200)).andExpect(status().isOk())
                .andExpect(jsonPath("$.chunking_strategy.static.max_chunk_size_tokens").value(400));
        String automatic = file("b.txt", utf8("dois"));
        post(path, "{\"file_id\":\"" + automatic + "\",\"chunking_strategy\":{\"type\":\"auto\"}}")
                .andExpect(jsonPath("$.chunking_strategy.type").value("static"))
                .andExpect(jsonPath("$.chunking_strategy.static.max_chunk_size_tokens").value(600))
                .andExpect(jsonPath("$.chunking_strategy.static.chunk_overlap_tokens").value(100));
    }

    @Test
    void search() throws Exception {
        String store = store("{}");
        indexed(store, "troca.txt", "Prazo para troca trinta dias");
        indexed(store, "entrega.txt", "Prazo para entrega cinco dias");
        upload("/knowledge-bases/" + store + "/documents", "loja.pdf", Pdfs.of("Endereco central", "Telefone comercial"), null);
        settled(store);
        String path = "/v1/vector_stores/" + store + "/search";

        String page = body(post(path, "{\"query\":\"prazo para troca\",\"max_num_results\":3}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3))).andExpect(jsonPath("$.data[0].filename").value("troca.txt")));
        assertMatches("vector_store_search", page);
        List<Number> scores = com.jayway.jsonpath.JsonPath.read(page, "$.data[*].score");
        assertThat(scores).isSortedAccordingTo((a, b) -> Double.compare(b.doubleValue(), a.doubleValue()));
        post(path, "{\"query\":[\"telefone comercial\",\"prazo para troca\"],\"ranking_options\":{\"score_threshold\":0.7}}")
                .andExpect(jsonPath("$.data", hasSize(2))).andExpect(jsonPath("$.data[?(@.filename=='loja.pdf')].attributes.page").value(2));

        post(path, "{\"query\":\"a\",\"filters\":{\"type\":\"eq\"}}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.param").value("filters"));
        post(path, "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.param").value("query"));
        post(path, "{\"query\":\"a\",\"max_num_results\":51}").andExpect(status().isBadRequest());
    }
}
