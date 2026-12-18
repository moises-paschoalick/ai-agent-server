package ai.agent.tools;

import ai.agent.flows.FlowService;
import ai.agent.flows.FlowViews;
import ai.agent.support.StubChatModel;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /assistants/generate: instructions and tools proposed by the model for a new assistant, never saved. */
@SpringBootTest
@AutoConfigureMockMvc
class AssistantGeneratorControllerTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.data-dir", dataDir::toString);
    }

    private static final String NEW_TOOL = "{\"name\":\"get_weather\",\"description\":\"Tempo de uma cidade.\","
            + "\"parameters\":{\"type\":\"object\",\"properties\":{\"city\":{\"type\":\"string\",\"description\":\"Cidade\"}},"
            + "\"required\":[\"city\"]}}";
    private static final String REQUEST = "{\"name\":\"Atendente\",\"description\":\"responde clientes sobre pedidos pelo código\"}";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private FlowService flows;

    @BeforeEach
    void setUp() {
        model.reset();
        if (flows.published("consultar_pedido_loja").isEmpty()) {
            FlowViews.Request request = JsonMapper.builder().build().readValue("""
                    {"trigger":{"name":"consultar_pedido_loja","description":"Consulta um pedido pelo código","parameters":{"type":"object",
                      "properties":{"pedido_id":{"type":"string"}},"required":["pedido_id"]}},
                     "nodes":[{"id":"out","type":"tool-output","config":{}}],
                     "edges":[{"source":"trigger","target":"out"}]}""", FlowViews.Request.class);
            flows.publish(flows.create(request).id());
        }
    }

    private ResultActions generate(String json) throws Exception {
        return mvc.perform(post("/assistants/generate").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String assistants() throws Exception {
        return mvc.perform(get("/v1/assistants")).andReturn().getResponse().getContentAsString();
    }

    @Test
    void proposesInstructionsAndToolsWithoutSavingAnything() throws Exception {
        String before = assistants();
        model.enqueueText("```json\n{\"instructions\":\"Você é o atendente. Use consultar_pedido_loja e get_weather.\",\"tools\":["
                + "{\"use\":\"consultar_pedido_loja\"},{\"use\":\"calculate\"}," + NEW_TOOL + "]}\n```");

        generate(REQUEST)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instructions").value("Você é o atendente. Use consultar_pedido_loja e get_weather."))
                .andExpect(jsonPath("$.tools[0].type").value("function"))
                .andExpect(jsonPath("$.tools[0].function.name").value("consultar_pedido_loja"))
                .andExpect(jsonPath("$.tools[0].function.description").value("Consulta um pedido pelo código"))
                .andExpect(jsonPath("$.tools[0].function.parameters.required[0]").value("pedido_id"))
                .andExpect(jsonPath("$.tools[1].function.name").value("calculate"))
                .andExpect(jsonPath("$.tools[1].function.parameters").doesNotExist())
                .andExpect(jsonPath("$.tools[2].function.name").value("get_weather"))
                .andExpect(jsonPath("$.tools[2].function.parameters.properties.city.type").value("string"));

        assertThat(assistants()).isEqualTo(before);
        assertThat(model.calls()).isEqualTo(1);
        String prompt = ((SystemMessage) model.lastRequest().messages().getFirst()).text();
        assertThat(prompt).contains("consultar_pedido_loja (flow)").contains("calculate (system)");
        assertThat(((UserMessage) model.lastRequest().messages().getLast()).singleText())
                .contains("Atendente").contains("responde clientes sobre pedidos pelo código").endsWith(AssistantGenerator.LANGUAGE_RULE);
        assertThat(prompt).contains("not of the name nor of the existing tools").contains("name: in English");
    }

    @Test
    void aProposalWithoutToolsIsValid() throws Exception {
        model.enqueueText("{\"instructions\":\"Converse com educação.\"}");

        generate(REQUEST).andExpect(status().isOk()).andExpect(jsonPath("$.tools").isEmpty());
    }

    @Test
    void anUnknownUseGetsASecondAttemptWithTheReason() throws Exception {
        model.enqueueText("{\"instructions\":\"x\",\"tools\":[{\"use\":\"nao_existe\"}]}");
        model.enqueueText("{\"instructions\":\"x\",\"tools\":[]}");

        generate(REQUEST).andExpect(status().isOk());

        assertThat(model.calls()).isEqualTo(2);
        assertThat(((UserMessage) model.lastRequest().messages().getLast()).singleText()).contains("Invalid:").contains("nao_existe");
    }

    @Test
    void aToolNamedInTheInstructionsAndNotDeclaredGetsASecondAttempt() throws Exception {
        model.enqueueText("{\"instructions\":\"# Tools\\n- `find_patient`: call it first.\\n- Then call get_weather.\"}");
        model.enqueueText("{\"instructions\":\"- `get_weather`: call it with `city`.\",\"tools\":[" + NEW_TOOL + "]}");

        generate(REQUEST).andExpect(status().isOk()).andExpect(jsonPath("$.tools[0].function.name").value("get_weather"));

        assertThat(model.calls()).isEqualTo(2);
        assertThat(((UserMessage) model.lastRequest().messages().getLast()).singleText()).contains("find_patient, get_weather");
    }

    @Test
    void undeclaredToolsAreFoundInPortugueseInstructionsToo() throws Exception {
        model.enqueueText("{\"instructions\":\"Para achar o paciente, chame a ferramenta `find_patient`. Depois use get_weather.\"}");
        model.enqueueText("{\"instructions\":\"Converse.\"}");

        generate(REQUEST).andExpect(status().isOk());

        assertThat(((UserMessage) model.lastRequest().messages().getLast()).singleText()).contains("find_patient, get_weather");
    }

    @Test
    void argumentsAndFixedValuesInTheInstructionsAreNotTools() throws Exception {
        String tool = "{\"name\":\"open_ticket\",\"description\":\"x\",\"parameters\":{\"type\":\"object\",\"properties\":"
                + "{\"order_code\":{\"type\":\"string\",\"description\":\"x\"}}}}";
        model.enqueueText("{\"instructions\":\"- `order_code`: ask for it.\\nCount days with date_calc, use `business_days`.\",\"tools\":["
                + "{\"use\":\"date_calc\"}," + tool + "]}");

        generate(REQUEST).andExpect(status().isOk());

        assertThat(model.calls()).isEqualTo(1);
    }

    @Test
    void aNewToolWithAReservedOrRepeatedNameIsRejected() throws Exception {
        String calculate = "{\"instructions\":\"x\",\"tools\":[{\"name\":\"calculate\",\"parameters\":{\"type\":\"object\",\"properties\":{}}}]}";
        model.enqueueText(calculate);
        model.enqueueText("{\"instructions\":\"x\",\"tools\":[" + NEW_TOOL + "," + NEW_TOOL + "]}");

        generate(REQUEST)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.message").value(containsString("appears twice")));
        assertThat(((UserMessage) model.lastRequest().messages().getLast()).singleText()).contains("system tool");
    }

    @Test
    void twoInvalidRepliesAre502() throws Exception {
        model.enqueueText("Desculpe.");
        model.enqueueText("{\"instructions\":\"  \"}");

        generate(REQUEST)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("server_error"))
                .andExpect(jsonPath("$.error.message").value(containsString("instructions")));
        assertThat(model.calls()).isEqualTo(2);
    }

    @Test
    void invalidRequestsAre400WithoutCallingTheModel() throws Exception {
        generate("{\"name\":\"Atendente\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request")).andExpect(jsonPath("$.error.message").value(containsString("description")));
        generate("{\"description\":\"x\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value(containsString("name")));
        generate("{\"name\":\"" + "a".repeat(257) + "\",\"description\":\"x\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(containsString("name")));
        generate("{\"name\":\"A\",\"description\":\"" + "a".repeat(2001) + "\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(containsString("description")));
        generate("{\"name\":\"A\",\"description\":\"x\",\"model\":\"offline:x\"}").andExpect(status().isBadRequest());

        assertThat(model.calls()).isZero();
    }
}
