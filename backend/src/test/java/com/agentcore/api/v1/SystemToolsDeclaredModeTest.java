package com.agentcore.api.v1;

import com.agentcore.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static com.agentcore.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** agent.tools.system-mode=declared: an assistant gets only the system tools it declares. */
@SpringBootTest(properties = "agent.tools.system-mode=declared")
@AutoConfigureMockMvc
class SystemToolsDeclaredModeTest {

    private static final String CALCULATE = "{\"type\":\"function\",\"function\":{\"name\":\"calculate\"}}";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;

    private RunsApi api;

    @BeforeEach
    void setUp() {
        model.reset();
        api = new RunsApi(mvc);
    }

    private String assistant(String tools) throws Exception {
        return JsonPath.read(api.body(api.postJson("/v1/assistants",
                "{\"model\":\"stub:stub-model\",\"tools\":[" + tools + "]}").andExpect(status().isOk())), "$.id");
    }

    private static List<String> names(List<ToolSpecification> specs) {
        return specs.stream().map(ToolSpecification::name).toList();
    }

    private String chatThread() throws Exception {
        return JsonPath.read(api.body(mvc.perform(post("/threads"))), "$.conversation_id");
    }

    @Test
    void runGetsOnlyTheDeclaredSystemToolAndRunsItOnTheServer() throws Exception {
        String assistantId = assistant(RunsApi.ORDER_TOOL + "," + CALCULATE);
        String threadId = api.thread();
        model.enqueueToolCalls(call("call_1", "calculate", "{\"expression\":\"round((1250*0.15)+32, 2)\"}"));
        model.enqueueText("219,5");

        String runId = api.run(threadId, assistantId);
        api.awaitStatus(threadId, runId, "completed");

        assertThat(names(model.requests().getFirst().toolSpecifications())).containsExactlyInAnyOrder("get_order_status", "calculate");
        assertThat(((ToolExecutionResultMessage) model.requests().get(1).messages().getLast()).text()).isEqualTo("219.5");
        // the declaration is not a client tool: the run never asked for tool outputs
        assertThat(model.requests().getFirst().toolSpecifications().stream().filter(t -> t.name().equals("calculate")).toList())
                .singleElement()
                .satisfies(t -> assertThat(t.description()).startsWith("Calculates an arithmetic expression"));
    }

    @Test
    void assistantWithoutDeclarationsGetsNoSystemTools() throws Exception {
        String assistantId = assistant(RunsApi.ORDER_TOOL);
        String threadId = api.thread();
        model.enqueueText("ok");

        api.awaitStatus(threadId, api.run(threadId, assistantId), "completed");

        assertThat(names(model.requests().getFirst().toolSpecifications())).containsExactly("get_order_status");
    }

    @Test
    void chatWithAnAssistantFollowsItsDeclarations() throws Exception {
        String assistantId = assistant(CALCULATE);
        model.enqueueToolCalls(call("call_1", "get_current_datetime", "{}"));
        model.enqueueText("ok");

        api.postJson("/chat", "{\"conversation_id\":\"" + chatThread() + "\",\"prompt\":\"que horas são?\",\"assistant_id\":\""
                + assistantId + "\"}").andExpect(status().isOk());

        assertThat(names(model.requests().getFirst().toolSpecifications())).containsExactly("calculate");
        assertThat(((ToolExecutionResultMessage) model.requests().get(1).messages().getLast()).text())
                .isEqualTo("Unknown tool 'get_current_datetime'.");
    }

    @Test
    void chatWithoutAssistantGetsEverySystemTool() throws Exception {
        model.enqueueText("ok");

        api.postJson("/chat", "{\"conversation_id\":\"" + chatThread() + "\",\"prompt\":\"oi\"}").andExpect(status().isOk());

        assertThat(names(model.requests().getFirst().toolSpecifications()))
                .contains("calculate", "convert_timezone", "date_calc", "get_current_datetime", "get_order_status");
    }
}
