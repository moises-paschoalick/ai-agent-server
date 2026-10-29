package com.agentcore.tools;

import com.agentcore.support.StubChatModel;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /tools/generate: a tool suggested by the model, checked with the catalog rules and never saved. */
@SpringBootTest
@AutoConfigureMockMvc
class ToolGeneratorControllerTest {

    private static final String ORDER_TOOL = "{\"name\":\"get_order_status\",\"description\":\"Consulta o status de um pedido.\","
            + "\"parameters\":{\"type\":\"object\",\"properties\":{\"order_id\":{\"type\":\"string\","
            + "\"description\":\"Número do pedido\"}},\"required\":[\"order_id\"]}}";
    private static final String BAD_SCHEMA = "{\"name\":\"ping\",\"parameters\":{\"type\":\"object\","
            + "\"properties\":{\"x\":{\"type\":\"banana\"}}}}";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;

    @BeforeEach
    void setUp() {
        model.reset();
    }

    @AfterEach
    void restoreModel() throws Exception {
        mvc.perform(put("/model").contentType(MediaType.APPLICATION_JSON).content("{\"model\":\"\"}"))
                .andExpect(status().isOk());
    }

    private ResultActions generate(String json) throws Exception {
        return mvc.perform(post("/tools/generate").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String catalog() throws Exception {
        return mvc.perform(get("/tools")).andReturn().getResponse().getContentAsString();
    }

    @Test
    void returnsTheGeneratedToolWithoutSavingIt() throws Exception {
        String before = catalog();
        model.enqueueText("```json\n" + ORDER_TOOL + "\n```");

        generate("{\"description\":\"consulta o status de um pedido pelo número\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("get_order_status"))
                .andExpect(jsonPath("$.description").value("Consulta o status de um pedido."))
                .andExpect(jsonPath("$.parameters.properties.order_id.type").value("string"))
                .andExpect(jsonPath("$.parameters.required[0]").value("order_id"));

        assertThat(catalog()).isEqualTo(before);
        assertThat(model.calls()).isEqualTo(1);
        List<ChatMessage> sent = model.lastRequest().messages();
        assertThat(((UserMessage) sent.getLast()).singleText()).isEqualTo("consulta o status de um pedido pelo número");
        assertThat(model.lastRequest().toolSpecifications()).isNullOrEmpty();
    }

    @Test
    void usesTheModelOfTheRequest() throws Exception {
        model.enqueueText(ORDER_TOOL);

        generate("{\"description\":\"status do pedido\",\"model\":\"outro\"}").andExpect(status().isOk());

        assertThat(model.lastModelName()).isEqualTo("outro");
    }

    @Test
    void withoutModelUsesTheGlobalOne() throws Exception {
        mvc.perform(put("/model").contentType(MediaType.APPLICATION_JSON).content("{\"model\":\"global\"}"))
                .andExpect(status().isOk());
        model.enqueueText(ORDER_TOOL);

        generate("{\"description\":\"status do pedido\"}").andExpect(status().isOk());

        assertThat(model.lastModelName()).isEqualTo("global");
    }

    @Test
    void blankDescriptionIs400WithoutCallingTheModel() throws Exception {
        generate("{\"description\":\"  \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
        generate("{}").andExpect(status().isBadRequest());

        assertThat(model.calls()).isZero();
    }

    @Test
    void tooLongDescriptionIs400WithoutCallingTheModel() throws Exception {
        generate("{\"description\":\"" + "a".repeat(ToolGenerator.MAX_DESCRIPTION_LENGTH + 1) + "\"}")
                .andExpect(status().isBadRequest());

        assertThat(model.calls()).isZero();
    }

    @Test
    void inactiveProviderIs400WithoutCallingTheModel() throws Exception {
        generate("{\"description\":\"status do pedido\",\"model\":\"offline:x\"}")
                .andExpect(status().isBadRequest());

        assertThat(model.calls()).isZero();
    }

    @Test
    void aSecondAttemptFixesAnInvalidReplyWithTheReason() throws Exception {
        model.enqueueText("Desculpe, não entendi.");
        model.enqueueText(ORDER_TOOL);

        generate("{\"description\":\"status do pedido\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("get_order_status"));

        assertThat(model.calls()).isEqualTo(2);
        List<ChatMessage> retry = model.lastRequest().messages();
        assertThat(((UserMessage) retry.getLast()).singleText()).contains("Invalid:").contains("not a JSON object");
    }

    @Test
    void twoInvalidRepliesAre502WithTheReason() throws Exception {
        model.enqueueText(BAD_SCHEMA);
        model.enqueueText(BAD_SCHEMA);

        generate("{\"description\":\"ping\"}")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("server_error"))
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("banana")));

        assertThat(model.calls()).isEqualTo(2);
    }

    @Test
    void theNameOfASystemToolIsRejected() throws Exception {
        String calculate = "{\"name\":\"calculate\",\"parameters\":{\"type\":\"object\",\"properties\":{}}}";
        model.enqueueText(calculate);
        model.enqueueText(calculate);

        generate("{\"description\":\"faz contas\"}")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("server_error"));
    }

    @Test
    void aFailingModelIs502() throws Exception {
        model.enqueueFailure(new RuntimeException("boom"));

        generate("{\"description\":\"status do pedido\"}")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("server_error"));
    }
}
