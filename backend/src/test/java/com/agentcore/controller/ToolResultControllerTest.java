package com.agentcore.controller;

import com.agentcore.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static com.agentcore.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "agent.engine.max-tool-rounds=2")
@AutoConfigureMockMvc
class ToolResultControllerTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;

    private String threadId;

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        threadId = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(), "$.conversation_id");
    }

    private ResultActions chat(String prompt) throws Exception {
        return mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"" + prompt + "\"}"));
    }

    private ResultActions result(String json) throws Exception {
        return mvc.perform(post("/tools/result").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions result(String toolName, String output, String callId) throws Exception {
        return result("{\"conversation_id\":\"" + threadId + "\",\"tool_name\":\"" + toolName + "\",\"tool_output\":\""
                + output + "\"" + (callId == null ? "" : ",\"tool_call_id\":\"" + callId + "\"") + "}");
    }

    private void askOrderStatus() throws Exception {
        model.enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        chat("status do pedido A-1001?").andExpect(jsonPath("$.type").value("tool_call"));
    }

    @Test
    void fullCycleResumesTheConversation() throws Exception {
        askOrderStatus();
        model.enqueueText("Seu pedido foi enviado.");

        result("get_order_status", "shipped", "call_9")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("message"))
                .andExpect(jsonPath("$.content").value("Seu pedido foi enviado."));

        List<ChatMessage> sent = model.requests().get(1).messages();
        ToolExecutionResultMessage toolResult = (ToolExecutionResultMessage) sent.getLast();
        assertThat(toolResult.id()).isEqualTo("call_9");
        assertThat(toolResult.text()).isEqualTo("shipped");
    }

    @Test
    void emptyOutputIsAccepted() throws Exception {
        askOrderStatus();
        model.enqueueText("Sem informação.");

        result("get_order_status", "", null).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("message"));
        assertThat(((ToolExecutionResultMessage) model.requests().get(1).messages().getLast()).text()).isEmpty();
    }

    @Test
    void missingOutputIsRejected() throws Exception {
        askOrderStatus();
        result("{\"conversation_id\":\"" + threadId + "\",\"tool_name\":\"get_order_status\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
    }

    @Test
    void withoutIdTheOldestPendingIsUsed() throws Exception {
        askOrderStatus();
        model.enqueueText("ok");

        result("get_order_status", "shipped", null).andExpect(status().isOk());
        assertThat(((ToolExecutionResultMessage) model.requests().get(1).messages().getLast()).id()).isEqualTo("call_9");
    }

    @Test
    void repeatedIdConflicts() throws Exception {
        askOrderStatus();
        model.enqueueText("ok");
        result("get_order_status", "shipped", "call_9").andExpect(status().isOk());

        result("get_order_status", "shipped", "call_9")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("conflict"));
    }

    @Test
    void noPendingCallConflicts() throws Exception {
        result("get_order_status", "shipped", null).andExpect(status().isConflict());
    }

    @Test
    void differentToolNameIsRejected() throws Exception {
        askOrderStatus();
        result("get_weather", "20C", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
    }

    @Test
    void unknownConversationIs404WithoutCallingTheModel() throws Exception {
        result("{\"conversation_id\":\"thread_fantasma\",\"tool_name\":\"x\",\"tool_output\":\"y\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("not_found"));
        assertThat(model.calls()).isZero();
    }

    @Test
    void twoClientToolsAreDeliveredOneAtATime() throws Exception {
        model.enqueueToolCalls(call("call_a", "get_weather", "{\"city\":\"Campinas\"}"),
                call("call_b", "get_order_status", "{\"order_id\":\"A-1\"}"));
        chat("clima e pedido").andExpect(jsonPath("$.tool").value("get_weather"));

        result("get_weather", "25C", "call_a")
                .andExpect(jsonPath("$.type").value("tool_call"))
                .andExpect(jsonPath("$.tool").value("get_order_status"))
                .andExpect(jsonPath("$.tool_call_id").value("call_b"));
        assertThat(model.requests()).hasSize(1);

        model.enqueueText("25C e pedido enviado.");
        result("get_order_status", "shipped", "call_b").andExpect(jsonPath("$.content").value("25C e pedido enviado."));

        assertThat(model.requests()).hasSize(2);
        List<ChatMessage> sent = model.requests().get(1).messages();
        assertThat(sent.subList(sent.size() - 2, sent.size())).extracting(m -> ((ToolExecutionResultMessage) m).text())
                .containsExactly("25C", "shipped");
    }

    @Test
    void roundLimitCountsResumedTurns() throws Exception {
        askOrderStatus();
        model.enqueueToolCalls(call("call_x", "get_order_status", "{\"order_id\":\"A-2\"}"));
        result("get_order_status", "shipped", "call_9").andExpect(jsonPath("$.type").value("tool_call"));

        model.enqueueToolCalls(call("call_y", "get_current_datetime", "{}"));
        result("get_order_status", "shipped", "call_x")
                .andExpect(jsonPath("$.type").value("message"))
                .andExpect(jsonPath("$.content").value("Stopped: the tool round limit (2) was reached."));
    }
}
