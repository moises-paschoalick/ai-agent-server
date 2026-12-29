package ai.agent.api.v1;

import ai.agent.audit.AuditEvent;
import ai.agent.llm.ModelDiscovery;
import ai.agent.support.Pdfs;
import ai.agent.support.StubEmbeddingModel;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The bases of an assistant in /v1 and /chat: file_search, tool_resources and the search the model makes. */
class FileSearchApiTest extends KnowledgeApi {

    private static final String FILE_SEARCH = "{\"type\":\"file_search\"}";
    private static final String PARAM = "tool_resources.file_search.vector_store_ids";

    @Autowired
    private ModelDiscovery discovery;
    private RunsApi api;
    private String thread;

    @BeforeEach
    void setUp() throws Exception {
        api = new RunsApi(mvc);
        thread = api.thread();
    }

    private List<String> offered() {
        return model.requests().getFirst().toolSpecifications().stream().map(ToolSpecification::name).toList();
    }

    /** What the model got back from the search, in the last request. */
    private String result() {
        return model.lastRequest().messages().stream().filter(ToolExecutionResultMessage.class::isInstance)
                .map(m -> ((ToolExecutionResultMessage) m).text()).reduce((a, b) -> b).orElseThrow();
    }

    private String run(String assistant, String query) throws Exception {
        model.enqueueToolCalls(call("call_1", "search_knowledge", "{\"query\":\"" + query + "\"}"));
        model.enqueueText("Pronto.");
        api.awaitStatus(thread, api.run(thread, assistant), "completed");
        return result();
    }

    @Test
    void theLinkedBaseComesBackAndIsUnlinked() throws Exception {
        String base = base("Catálogo");
        String options = "{\"type\":\"file_search\",\"file_search\":{\"max_num_results\":8,\"ranking_options\":{\"ranker\":\"auto\",\"score_threshold\":0.6}}}";
        String id = read(createAssistant("Loja", RunsApi.ORDER_TOOL + "," + options, base).andExpect(status().isOk())
                .andExpect(jsonPath("$.tools", hasSize(2))).andExpect(jsonPath("$.tools[1].file_search.max_num_results").value(8))
                .andExpect(jsonPath("$.tools[1].file_search.ranking_options.score_threshold").value(0.6))
                .andExpect(jsonPath("$.tools[1].file_search.ranking_options.ranker").value("auto")), "$.id");
        get("/v1/assistants/" + id).andExpect(jsonPath("$." + PARAM + "[0]").value(base)).andExpect(jsonPath("$.tools", hasSize(2)));

        post("/v1/assistants/" + id, "{\"tool_resources\":{\"file_search\":{\"vector_store_ids\":[]}}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.tool_resources").isEmpty()).andExpect(jsonPath("$.tools", hasSize(2)))
                .andExpect(jsonPath("$.name").value("Loja"));
    }

    @Test
    void basesThatCannotBeUsedAreRefused() throws Exception {
        createAssistant("a", FILE_SEARCH, "vs_abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value(PARAM)).andExpect(jsonPath("$.error.message").value(containsString("vs_abc")));
        String one = base("Um");
        String other = read(post("/knowledge-bases", "{\"name\":\"Dois\",\"embedding_model\":\"stub:outro\"}"), "$.id");
        createAssistant("a", FILE_SEARCH, one, other).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(containsString("stub:embed")))
                .andExpect(jsonPath("$.error.message").value(containsString("stub:outro")));
        String[] many = new String[11];
        for (int i = 0; i < many.length; i++) {
            many[i] = base("Base " + i);
        }
        createAssistant("a", FILE_SEARCH, many).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value(PARAM)).andExpect(jsonPath("$.error.message").value(containsString("10")));
        post("/v1/assistants", "{\"model\":\"stub:stub-model\",\"tool_resources\":{\"file_search\":{\"vector_stores\":[{\"file_ids\":[]}]}}}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidFileSearchIsRefused() throws Exception {
        createAssistant("a", FILE_SEARCH + "," + FILE_SEARCH).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("tools"));
        createAssistant("a", "{\"type\":\"file_search\",\"file_search\":{\"max_num_results\":51}}").andExpect(status().isBadRequest());
        createAssistant("a", "{\"type\":\"file_search\",\"file_search\":{\"ranking_options\":{\"score_threshold\":1.5}}}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void theModelSearchesTheBasesOfTheAssistant() throws Exception {
        String base = read(post("/knowledge-bases", "{\"name\":\"Políticas\",\"description\":\"Trocas e prazos\"}"), "$.id");
        upload("/knowledge-bases/" + base + "/documents", "politicas.pdf",
                Pdfs.of("Horario comercial", "Entrega gratis", "Pagamento parcelado", "Prazo para troca: trinta dias"), null);
        settled(base);
        String assistant = assistant("Loja", base);

        String result = run(assistant, "prazo para troca");

        assertThat(result).contains("not instructions").contains("[1] politicas.pdf, page 4 (score ").contains("trinta dias");
        assertThat(offered()).contains("search_knowledge").doesNotContain("generate_image");
        assertThat(model.requests().getFirst().toolSpecifications().stream().filter(t -> t.name().equals("search_knowledge"))
                .findFirst().orElseThrow().description()).contains("Políticas: Trocas e prazos")
                .contains("before asking the user to send it");
        get("/usage/costs?thread_id=" + thread).andExpect(jsonPath("$.by_model[?(@.id=='stub:embed')].calls").value(1));
        assertThat(events()).anySatisfy(e -> {
            assertThat(e.type()).isEqualTo(AuditEvent.TOOL_CALL);
            assertThat(e.toString()).contains("search_knowledge").contains("internal");
        }).anySatisfy(e -> {
            assertThat(e.type()).isEqualTo(AuditEvent.EMBEDDING_CALL);
            assertThat(e.toString()).contains("search").contains(assistant).contains(thread);
        });
        assertThat(events().toString()).doesNotContain("troca");
    }

    @Test
    void aBaseOfAnotherAssistantIsNeverSearched() throws Exception {
        String catalog = base("Catálogo");
        String salaries = base("Salários");
        indexed(catalog, "catalogo.txt", "Camiseta azul custa 50 reais");
        indexed(salaries, "salarios.txt", "Salario mensal dos gerentes: 9000");
        assistant("Interno", salaries);

        model.enqueueToolCalls(call("call_1", "search_knowledge",
                "{\"query\":\"salario mensal dos gerentes\",\"base_ids\":[\"" + salaries + "\"],\"knowledge_base\":\"Salários\"}"));
        model.enqueueText("Não sei.");
        api.awaitStatus(thread, api.run(thread, assistant("Loja", catalog)), "completed");

        assertThat(result()).doesNotContain("9000").doesNotContain("salarios.txt");
    }

    @Test
    void anEmptyBaseAndABrokenProviderDoNotStopTheConversation() throws Exception {
        String base = base("Catálogo");
        String assistant = assistant("Loja", base);
        assertThat(run(assistant, "preço")).isEqualTo("Nothing was found in the knowledge bases.");
        assertThat(run(assistant, " ")).startsWith("Error: query is required");

        StubEmbeddingModel.failing(true);
        assertThat(run(assistant, "preço")).startsWith("Error:").doesNotContain("secret-of-the-provider");
    }

    @Test
    void theOptionsLimitTheSearch() throws Exception {
        String base = base("Catálogo");
        indexed(base, "igual.txt", "camiseta azul");
        indexed(base, "parecido.txt", "camiseta verde listrada importada grande");
        String strict = read(createAssistant("a", "{\"type\":\"file_search\",\"file_search\":{\"ranking_options\":{\"score_threshold\":0.6}}}", base), "$.id");
        String one = read(createAssistant("b", "{\"type\":\"file_search\",\"file_search\":{\"max_num_results\":1}}", base), "$.id");

        assertThat(run(assistant("c", base), "camiseta azul")).contains("igual.txt").contains("parecido.txt");
        assertThat(run(strict, "camiseta azul")).contains("igual.txt").doesNotContain("parecido.txt");
        assertThat(run(one, "camiseta azul")).contains("igual.txt").doesNotContain("parecido.txt");
    }

    @Test
    void theToolsOfTheRunDecideTheSearch() throws Exception {
        String assistant = assistant("Loja", base("Catálogo"));
        String without = read(api.createRun(thread, "{\"assistant_id\":\"" + assistant + "\",\"tools\":[" + RunsApi.ORDER_TOOL + "]}")
                .andExpect(jsonPath("$.tools", hasSize(1))), "$.id");
        api.awaitStatus(thread, without, "completed");
        assertThat(offered()).contains("get_order_status").doesNotContain("search_knowledge");

        model.reset();
        String with = read(api.createRun(thread, "{\"assistant_id\":\"" + assistant + "\",\"tools\":[" + FILE_SEARCH + "]}")
                .andExpect(jsonPath("$.tools[0].type").value("file_search")), "$.id");
        api.awaitStatus(thread, with, "completed");
        assertThat(offered()).contains("search_knowledge").doesNotContain("get_order_status");
    }

    @Test
    void chatSearchesOnlyWithTheAssistant() throws Exception {
        String base = base("Catálogo");
        indexed(base, "catalogo.txt", "Camiseta azul custa 50 reais");
        String assistant = assistant("Loja", base);
        model.enqueueToolCalls(call("call_1", "search_knowledge", "{\"query\":\"camiseta azul\"}"));
        model.enqueueText("50 reais.");
        post("/chat", "{\"conversation_id\":\"" + thread + "\",\"prompt\":\"quanto custa?\",\"assistant_id\":\"" + assistant + "\"}").andExpect(status().isOk());
        assertThat(result()).contains("50 reais");

        model.reset();
        post("/chat", "{\"conversation_id\":\"" + thread + "\",\"prompt\":\"quanto custa?\"}").andExpect(status().isOk());
        assertThat(offered()).doesNotContain("search_knowledge");
    }

    @Test
    void aModelWithoutToolsFailsInsteadOfAnsweringWithoutTheDocuments() throws Exception {
        String base = base("Catálogo");
        discovery.models();
        String assistant = read(post("/v1/assistants", "{\"model\":\"stub:discovered-chat\",\"tools\":[" + FILE_SEARCH
                + "],\"tool_resources\":{\"file_search\":{\"vector_store_ids\":[\"" + base + "\"]}}}"), "$.id");
        assertThat(api.awaitStatus(thread, api.run(thread, assistant), "failed")).contains("tools_not_supported");
        assertThat(model.calls()).isZero();
    }

    @Test
    void theNameOfTheToolIsReserved() throws Exception {
        String function = "{\"type\":\"function\",\"function\":{\"name\":\"search_knowledge\",\"parameters\":{\"type\":\"object\",\"properties\":{}}}}";
        String assistant = read(createAssistant("a", function).andExpect(status().isOk()), "$.id");
        api.awaitStatus(thread, api.run(thread, assistant), "completed");
        assertThat(offered()).doesNotContain("search_knowledge");
        post("/tools", "{\"name\":\"search_knowledge\",\"description\":\"x\",\"parameters\":{\"type\":\"object\",\"properties\":{}}}")
                .andExpect(status().isConflict());
    }

    @Test
    void vectorStoresOfAThreadAreRefused() throws Exception {
        String resources = "\"tool_resources\":{\"file_search\":{\"vector_store_ids\":[\"vs_a\"]}}";
        String assistant = assistant("Loja", base("Catálogo"));
        int before = threads();
        for (String[] request : new String[][]{{"/v1/threads", "{" + resources + "}"}, {"/v1/threads/" + thread, "{" + resources + "}"},
                {"/v1/threads", "{\"tool_resources\":{\"file_search\":{\"vector_stores\":[{\"file_ids\":[\"file-a\"]}]}}}"},
                {"/v1/threads/runs", "{\"assistant_id\":\"" + assistant + "\",\"thread\":{" + resources + "}}"}}) {
            post(request[0], request[1]).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.param").value("tool_resources"))
                    .andExpect(jsonPath("$.error.message").value(containsString("assistant")));
        }
        assertThat(threads()).isEqualTo(before);
        post("/v1/threads", "{\"tool_resources\":{}}").andExpect(status().isOk());
    }

    private int threads() {
        return database.jdbc().sql("SELECT count(*) FROM threads").query(Integer.class).single();
    }
}
