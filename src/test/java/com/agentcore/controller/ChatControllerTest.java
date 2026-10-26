package com.agentcore.controller;

import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.StoredMessage;
import com.agentcore.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.exception.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static com.agentcore.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "agent.engine.max-tool-rounds=1")
@AutoConfigureMockMvc
class ChatControllerTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ConversationStore conversations;

    private String threadId;

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        threadId = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(), "$.conversation_id");
    }

    private ResultActions chat(String prompt) throws Exception {
        return mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversationId\":\"" + threadId + "\",\"prompt\":\"" + prompt + "\"}"));
    }

    @Test
    void answersWithTheModel() throws Exception {
        model.enqueueText("Olá!");
        chat("oi").andExpect(status().isOk()).andExpect(jsonPath("$.text").value("Olá!"));
    }

    @Test
    void systemToolIsUsedAndHistoryShowsOnlyVisibleMessages() throws Exception {
        model.enqueueToolCalls(call("call_1", "get_current_datetime", "{}"));
        model.enqueueText("São 14h.");

        chat("que horas são?").andExpect(status().isOk()).andExpect(jsonPath("$.text").value("São 14h."));

        mvc.perform(get("/threads/{id}/history", threadId))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].role").value("user"))
                .andExpect(jsonPath("$[0].content").value("que horas são?"))
                .andExpect(jsonPath("$[1].role").value("assistant"))
                .andExpect(jsonPath("$[1].content").value("São 14h."));
    }

    @Test
    void clientToolGetsANoticeAndIsClosedOnTheNextMessage() throws Exception {
        model.enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        chat("status do pedido A-1001?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(containsString("get_order_status")));

        model.enqueueText("Certo.");
        chat("deixa pra lá").andExpect(status().isOk()).andExpect(jsonPath("$.text").value("Certo."));

        ToolExecutionResultMessage closed = (ToolExecutionResultMessage) model.requests().get(1).messages().get(2);
        assertThat(closed.id()).isEqualTo("call_9");
        assertThat(closed.text()).isEqualTo("Tool call not executed.");
        assertThat(conversations.messages(threadId)).extracting(StoredMessage::content)
                .containsSubsequence("status do pedido A-1001?", "Tool call not executed.", "deixa pra lá");
    }

    @Test
    void roundLimitReturnsTheNotice() throws Exception {
        model.enqueueToolCalls(call("call_1", "get_current_datetime", "{}"));
        model.enqueueToolCalls(call("call_2", "get_current_datetime", "{}"));

        chat("loop").andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Stopped: the tool round limit (1) was reached."));
    }

    @Test
    void timeoutReturns504() throws Exception {
        model.enqueueFailure(new TimeoutException("slow"));
        chat("oi").andExpect(status().isGatewayTimeout()).andExpect(jsonPath("$.error.code").value("timeout"));
    }
}
