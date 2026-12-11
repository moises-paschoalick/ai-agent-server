package ai.agent.controller;

import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Base64;
import java.util.Collections;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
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
    private ai.agent.llm.ModelDiscovery discovery;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private ai.agent.media.MediaStore media;

    private String threadId;

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        discovery.models(); // the price comes only from the discovery cache
        threadId = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(), "$.conversation_id");
    }

    private ResultActions chat(String prompt) throws Exception {
        return mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"" + prompt + "\"}"));
    }

    @Test
    void answersWithAMessageAndMetadata() throws Exception {
        model.enqueueText("Olá!", new TokenUsage(3, 4));
        chat("oi").andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("message"))
                .andExpect(jsonPath("$.content").value("Olá!"))
                .andExpect(jsonPath("$.metadata.latency_ms").value(greaterThanOrEqualTo(0)))
                .andExpect(jsonPath("$.metadata.ttft_ms").value(greaterThanOrEqualTo(0)))
                .andExpect(jsonPath("$.metadata.total_tokens").value(7))
                .andExpect(jsonPath("$.metadata.prompt_tokens").value(3))
                .andExpect(jsonPath("$.metadata.completion_tokens").value(4))
                .andExpect(jsonPath("$.metadata.cost_usd").value(0.0000019)) // 3 × 0.1 + 4 × 0.4 per 1M
                .andExpect(jsonPath("$.metadata.model").value(StubChatModel.MODEL_NAME));
    }

    @Test
    void systemToolIsUsedAndHistoryShowsOnlyVisibleMessages() throws Exception {
        model.enqueueToolCalls(call("call_1", "get_current_datetime", "{}"));
        model.enqueueText("São 14h.");

        chat("que horas são?").andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("message"))
                .andExpect(jsonPath("$.content").value("São 14h."));

        mvc.perform(get("/threads/{id}/history", threadId))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].content").value("São 14h."));
    }

    @Test
    void clientToolIsReturnedAsToolCall() throws Exception {
        model.enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        chat("status do pedido A-1001?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("tool_call"))
                .andExpect(jsonPath("$.tool").value("get_order_status"))
                .andExpect(jsonPath("$.tool_input.order_id").value("A-1001"))
                .andExpect(jsonPath("$.tool_call_id").value("call_9"));
    }

    @Test
    void oldCamelCaseFieldIsRejected() throws Exception {
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversationId\":\"" + threadId + "\",\"prompt\":\"oi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
    }

    @Test
    void pendingCallIsClosedOnTheNextMessage() throws Exception {
        model.enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        chat("status do pedido A-1001?").andExpect(jsonPath("$.type").value("tool_call"));

        model.enqueueText("Certo.");
        chat("deixa pra lá").andExpect(status().isOk()).andExpect(jsonPath("$.content").value("Certo."));

        ToolExecutionResultMessage closed = (ToolExecutionResultMessage) model.requests().get(1).messages().get(2);
        assertThat(closed.id()).isEqualTo("call_9");
        assertThat(closed.text()).isEqualTo("Tool call not executed.");
        assertThat(conversations.messages(threadId)).extracting(StoredMessage::content)
                .containsSubsequence("status do pedido A-1001?", "Tool call not executed.", "deixa pra lá");
    }

    @Test
    void roundLimitReturnsTheNoticeAsAMessage() throws Exception {
        model.enqueueToolCalls(call("call_1", "get_current_datetime", "{}"));
        model.enqueueToolCalls(call("call_2", "get_current_datetime", "{}"));

        chat("loop").andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("message"))
                .andExpect(jsonPath("$.content").value("Stopped: the tool round limit (1) was reached."));
    }

    @Test
    void timeoutReturns504() throws Exception {
        model.enqueueFailure(new TimeoutException("slow"));
        chat("oi").andExpect(status().isGatewayTimeout()).andExpect(jsonPath("$.error.code").value("timeout"));
    }

    private static final String PNG = "data:image/png;base64,iVBORw0KGgo=";

    private ResultActions chatJson(String fields) throws Exception {
        return mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + threadId + "\"," + fields + "}"));
    }

    @Test
    void promptWithImageIsStoredAndSentToTheModel() throws Exception {
        model.enqueueText("Um gato.");
        chatJson("\"prompt\":\"o que é isto?\",\"images\":[\"" + PNG + "\"]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Um gato."));

        StoredMessage user = conversations.messages(threadId).getFirst();
        assertThat(user.content()).isEqualTo("o que é isto?");
        assertThat(user.images()).singleElement().satisfies(image -> {
            assertThat(image.mimeType()).isEqualTo("image/png");
            assertThat(media.find(image.mediaId())).hasValueSatisfying(c -> assertThat(c.bytes())
                    .isEqualTo(java.util.Base64.getDecoder().decode("iVBORw0KGgo=")));
        });
        assertThat(((UserMessage) model.requests().getFirst().messages().getFirst()).contents())
                .last().isInstanceOf(ImageContent.class);
    }

    @Test
    void imageWithoutPromptIsAccepted() throws Exception {
        model.enqueueText("Uma foto.");
        chatJson("\"images\":[\"" + PNG + "\"]").andExpect(status().isOk());

        StoredMessage user = conversations.messages(threadId).getFirst();
        assertThat(user.content()).isEmpty();
        assertThat(user.images()).hasSize(1);
    }

    @Test
    void noPromptAndNoImageIsRejected() throws Exception {
        chatJson("\"images\":[]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
    }

    @Test
    void invalidImageIsRejectedAndNothingIsWritten() throws Exception {
        chatJson("\"prompt\":\"oi\",\"images\":[\"data:image/bmp;base64,Qk0=\"]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"))
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("image/png")));
        chatJson("\"prompt\":\"oi\",\"images\":[\"https://exemplo.com/foto.png\"]")
                .andExpect(status().isBadRequest());

        assertThat(conversations.messages(threadId)).isEmpty();
        assertThat(model.requests()).isEmpty();
    }

    @Test
    void fourImagesOfAlmostFiveMegabytesFitInOneRequest() throws Exception {
        String big = "data:image/png;base64," + Base64.getEncoder().encodeToString(new byte[5 * 1024 * 1024 - 1024]);
        String images = String.join(",", Collections.nCopies(4, "\"" + big + "\""));
        model.enqueueText("ok");

        chatJson("\"prompt\":\"quatro\",\"images\":[" + images + "]").andExpect(status().isOk());

        assertThat(conversations.messages(threadId).getFirst().images()).hasSize(4);
    }
}
