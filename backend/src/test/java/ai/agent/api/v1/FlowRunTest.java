package ai.agent.api.v1;

import ai.agent.flows.FlowService;
import ai.agent.flows.FlowViews;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A /v1 run of an assistant that declares a flow's tool completes without requires_action. */
@SpringBootTest
@AutoConfigureMockMvc
class FlowRunTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.data-dir", dataDir::toString);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private FlowService flows;

    private RunsApi api;

    @BeforeEach
    void setUp() {
        model.reset();
        api = new RunsApi(mvc);
        if (flows.published("consultar_pedido").isEmpty()) {
            FlowViews.Request request = JsonMapper.builder().build().readValue("""
                    {"trigger":{"name":"consultar_pedido","description":"Order status","parameters":{"type":"object",
                      "properties":{"id":{"type":"string"}},"required":["id"]}},
                     "nodes":[{"id":"s","type":"set","config":{"operations":[{"op":"set","path":"msg.payload.status","value":"enviado"}]}},
                              {"id":"out","type":"tool-output","config":{}}],
                     "edges":[{"source":"trigger","target":"s"},{"source":"s","target":"out"}]}""", FlowViews.Request.class);
            flows.publish(flows.create(request).id());
        }
    }

    @Test
    void runCompletesWithoutRequiresAction() throws Exception {
        String assistant = JsonPath.read(api.body(api.postJson("/v1/assistants", """
                {"model":"stub:stub-model","tools":[{"type":"function","function":{"name":"consultar_pedido","description":"copy",
                 "parameters":{"type":"object","properties":{}}}}]}""").andExpect(status().isOk())), "$.id");
        model.enqueueToolCalls(call("call_1", "consultar_pedido", "{\"id\":\"A-1001\"}"));
        model.enqueueText("Seu pedido foi enviado.");

        String thread = api.thread();
        String run = api.run(thread, assistant);
        String completed = api.awaitStatus(thread, run, "completed");

        assertThat(JsonPath.<Object>read(completed, "$.required_action")).isNull();
        String messages = api.body(mvc.perform(get("/v1/threads/{t}/messages", thread)).andExpect(status().isOk()));
        List<String> texts = JsonPath.read(messages, "$.data[*].content[*].text.value");
        assertThat(texts).contains("Seu pedido foi enviado.");
        assertThat(model.requests().get(1).messages().toString()).contains("enviado").contains("A-1001");
    }

    @Test
    void aPlaygroundMessageIsARunWithTheStepsOfTheFlow() throws Exception {
        String assistant = JsonPath.read(api.body(api.postJson("/v1/assistants", """
                {"model":"stub:stub-model","tools":[{"type":"function","function":{"name":"consultar_pedido","description":"copy",
                 "parameters":{"type":"object","properties":{}}}}]}""").andExpect(status().isOk())), "$.id");
        model.enqueueToolCalls(call("call_p", "consultar_pedido", "{\"id\":\"A1002\"}"));
        model.enqueueText("O pedido A1002 foi enviado.");
        String thread = JsonPath.read(api.body(mvc.perform(post("/threads"))), "$.conversation_id");

        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON).content("""
                {"conversation_id":"%s","prompt":"busque o pedido A1002","assistant_id":"%s"}""".formatted(thread, assistant)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").value("O pedido A1002 foi enviado."));

        String runs = api.body(mvc.perform(get("/v1/threads/{t}/runs", thread)).andExpect(status().isOk()));
        assertThat(JsonPath.<List<String>>read(runs, "$.data[*].status")).containsExactly("completed");
        assertThat(JsonPath.<String>read(runs, "$.data[0].metadata.source")).isEqualTo("playground");
        assertThat(JsonPath.<String>read(runs, "$.data[0].assistant_id")).isEqualTo(assistant);
        String run = JsonPath.read(runs, "$.data[0].id");
        String steps = api.body(mvc.perform(get("/v1/threads/{t}/runs/{r}/steps", thread, run).param("order", "asc")).andExpect(status().isOk()));
        assertThat(JsonPath.<List<String>>read(steps, "$.data[*].type")).containsExactly("tool_calls", "message_creation");
        assertThat(JsonPath.<String>read(steps, "$.data[0].step_details.tool_calls[0].kind")).isEqualTo("flow");
        assertThat(JsonPath.<String>read(steps, "$.data[0].step_details.tool_calls[0].function.output")).contains("enviado");
    }

    @Test
    void theStepsOfTheRunShowTheFlowToolAndTheAnswer() throws Exception {
        String assistant = JsonPath.read(api.body(api.postJson("/v1/assistants", """
                {"model":"stub:stub-model","tools":[{"type":"function","function":{"name":"consultar_pedido","description":"copy",
                 "parameters":{"type":"object","properties":{}}}}]}""").andExpect(status().isOk())), "$.id");
        model.enqueueToolCalls(call("call_7", "consultar_pedido", "{\"id\":\"A-2002\"}"));
        model.enqueueText("Enviado.");
        String thread = api.thread();
        String run = api.run(thread, assistant);
        api.awaitStatus(thread, run, "completed");

        String steps = api.body(mvc.perform(get("/v1/threads/{t}/runs/{r}/steps", thread, run).param("order", "asc")).andExpect(status().isOk()));
        assertThat(JsonPath.<List<String>>read(steps, "$.data[*].type")).containsExactly("tool_calls", "message_creation");
        assertThat(JsonPath.<String>read(steps, "$.data[0].object")).isEqualTo("thread.run.step");
        assertThat(JsonPath.<String>read(steps, "$.data[0].step_details.tool_calls[0].function.name")).isEqualTo("consultar_pedido");
        assertThat(JsonPath.<String>read(steps, "$.data[0].step_details.tool_calls[0].function.arguments")).contains("A-2002");
        assertThat(JsonPath.<String>read(steps, "$.data[0].step_details.tool_calls[0].function.output")).contains("enviado");
        assertThat(JsonPath.<String>read(steps, "$.data[0].step_details.tool_calls[0].kind")).isEqualTo("flow");
        String execution = JsonPath.read(steps, "$.data[0].step_details.tool_calls[0].flow_execution.id");
        String flowId = JsonPath.read(steps, "$.data[0].step_details.tool_calls[0].flow_execution.flow_id");
        mvc.perform(get("/flows/{f}/executions/{e}", flowId, execution)).andExpect(status().isOk());
        assertThat(JsonPath.<String>read(steps, "$.data[0].model")).isEqualTo("stub:stub-model");

        // Default order is newest first, as in the OpenAI API
        String newest = api.body(mvc.perform(get("/v1/threads/{t}/runs/{r}/steps", thread, run)).andExpect(status().isOk()));
        assertThat(JsonPath.<String>read(newest, "$.data[0].type")).isEqualTo("message_creation");

        mvc.perform(get("/v1/threads/{t}/runs/{r}/steps", thread, "run_nope")).andExpect(status().isNotFound());
    }

    @Test
    void anAssistantKeepsTheDefinitionOfTheFlow() throws Exception {
        String byName = api.body(api.postJson("/v1/assistants", """
                {"model":"stub:stub-model","tools":[{"type":"function","function":{"name":"consultar_pedido"}}]}""").andExpect(status().isOk()));
        assertThat(JsonPath.<String>read(byName, "$.tools[0].function.description")).isEqualTo("Order status");
        assertThat(JsonPath.<List<String>>read(byName, "$.tools[0].function.parameters.required")).containsExactly("id");

        String id = JsonPath.read(byName, "$.id");
        String other = api.body(api.postJson("/v1/assistants/" + id, """
                {"tools":[{"type":"function","function":{"name":"consultar_pedido","description":"another copy",
                  "parameters":{"type":"object","properties":{}}}},
                 {"type":"function","function":{"name":"abrir_chamado","description":"client","parameters":{"type":"object","properties":{}}}}]}""")
                .andExpect(status().isOk()));
        assertThat(JsonPath.<String>read(other, "$.tools[0].function.description")).isEqualTo("Order status");
        assertThat(JsonPath.<String>read(other, "$.tools[1].function.description")).isEqualTo("client");
        String read = api.body(mvc.perform(get("/v1/assistants/{a}", id)).andExpect(status().isOk()));
        assertThat(JsonPath.<String>read(read, "$.tools[0].function.description")).isEqualTo("Order status");
    }
}
