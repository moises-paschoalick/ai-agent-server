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
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;

import static ai.agent.support.StubChatModel.call;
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
}
