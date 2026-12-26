package ai.agent.controller;

import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ai.agent.security.PlaygroundKeyFiles;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Each message of the playground (POST /chat with the playground key) is a run, continued by /tools/result, that never
 * blocks the thread.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PlaygroundRunsTest {

    static final String PLAYGROUND_KEY = "playground-key-runs-0123456789ab";

    @DynamicPropertySource
    static void playgroundKey(DynamicPropertyRegistry registry) {
        registry.add("agent.playground-key-file", () -> PlaygroundKeyFiles.write(PLAYGROUND_KEY));
    }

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
        return mvc.perform(post("/chat").header(HttpHeaders.AUTHORIZATION, "Bearer " + PLAYGROUND_KEY).contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"" + prompt + "\"}"));
    }

    private String runs() throws Exception {
        return mvc.perform(get("/v1/threads/{t}/runs", threadId).param("order", "asc")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void aMessageIsACompletedRunWithItsUsage() throws Exception {
        model.enqueueText("Olá!", new TokenUsage(12, 3));
        chat("oi").andExpect(status().isOk()).andExpect(jsonPath("$.type").value("message")).andExpect(jsonPath("$.content").value("Olá!"));

        String runs = runs();
        assertThat(JsonPath.<List<String>>read(runs, "$.data[*].status")).containsExactly("completed");
        assertThat(JsonPath.<String>read(runs, "$.data[0].metadata.source")).isEqualTo("playground");
        assertThat(JsonPath.<String>read(runs, "$.data[0].metadata.user_message_id")).startsWith("msg_");
        assertThat(JsonPath.<Object>read(runs, "$.data[0].assistant_id")).isNull();
        assertThat(JsonPath.<Integer>read(runs, "$.data[0].usage.total_tokens")).isPositive();
    }

    @Test
    void aClientToolPausesTheRunAndTheResultContinuesIt() throws Exception {
        model.enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        chat("status do pedido A-1001?").andExpect(jsonPath("$.type").value("tool_call"));
        String paused = runs();
        assertThat(JsonPath.<List<String>>read(paused, "$.data[*].status")).containsExactly("requires_action");
        assertThat(JsonPath.<List<String>>read(paused, "$.data[0].required_action.submit_tool_outputs.tool_calls[*].id")).containsExactly("call_9");
        assertThat(JsonPath.<Object>read(paused, "$.data[0].expires_at")).isNull();

        model.enqueueText("Seu pedido foi enviado.");
        mvc.perform(post("/tools/result").contentType(MediaType.APPLICATION_JSON).content(
                "{\"conversation_id\":\"" + threadId + "\",\"tool_name\":\"get_order_status\",\"tool_output\":\"shipped\",\"tool_call_id\":\"call_9\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").value("Seu pedido foi enviado."));

        String done = runs();
        assertThat(JsonPath.<List<String>>read(done, "$.data[*].status")).containsExactly("completed");
        String run = JsonPath.read(done, "$.data[0].id");
        String steps = mvc.perform(get("/v1/threads/{t}/runs/{r}/steps", threadId, run).param("order", "asc"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(steps, "$.data[*].type")).containsExactly("tool_calls", "message_creation");
        assertThat(JsonPath.<String>read(steps, "$.data[0].step_details.tool_calls[0].kind")).isEqualTo("client");
        assertThat(JsonPath.<String>read(steps, "$.data[0].step_details.tool_calls[0].function.output")).isEqualTo("shipped");
    }

    @Test
    void aNewMessageCancelsThePausedRun() throws Exception {
        model.enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        chat("status do pedido A-1001?").andExpect(jsonPath("$.type").value("tool_call"));
        model.enqueueText("Tudo bem.");
        chat("deixa pra lá").andExpect(status().isOk()).andExpect(jsonPath("$.content").value("Tudo bem."));

        assertThat(JsonPath.<List<String>>read(runs(), "$.data[*].status")).containsExactly("cancelled", "completed");
    }

    @Test
    void aPausedPlaygroundRunDoesNotBlockTheV1Api() throws Exception {
        model.enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        chat("status do pedido A-1001?").andExpect(jsonPath("$.type").value("tool_call"));

        mvc.perform(post("/v1/threads/{t}/messages", threadId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"user\",\"content\":\"outra coisa\"}")).andExpect(status().isOk());
        assertThat(JsonPath.<List<String>>read(runs(), "$.data[*].status")).containsExactly("cancelled");
    }

    @Test
    void aModelFailureLeavesTheRunFailed() throws Exception {
        model.enqueueFailure(new RuntimeException("boom"));
        chat("oi").andExpect(status().is5xxServerError());

        String runs = runs();
        assertThat(JsonPath.<List<String>>read(runs, "$.data[*].status")).containsExactly("failed");
        assertThat(JsonPath.<String>read(runs, "$.data[0].last_error.code")).isNotBlank();
    }

    @Test
    void theListShowsTheInputTheStatusAndTheTools() throws Exception {
        // Paused on a client tool, then abandoned: the tool never ran and counts as failed
        model.enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        chat("status do pedido A-1001?").andExpect(jsonPath("$.type").value("tool_call"));
        model.enqueueText("Tudo bem.");
        chat("deixa pra lá").andExpect(status().isOk());

        String list = mvc.perform(get("/playground/messages").param("limit", "100")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> mine = JsonPath.read(list, "$.data[?(@.thread_id == '" + threadId + "')].run_id");
        assertThat(mine).hasSize(2);
        String newest = "$.data[?(@.run_id == '" + mine.get(0) + "')]";
        String oldest = "$.data[?(@.run_id == '" + mine.get(1) + "')]";
        assertThat(JsonPath.<List<String>>read(list, newest + ".input.text")).containsExactly("deixa pra lá");
        assertThat(JsonPath.<List<String>>read(list, newest + ".status")).containsExactly("completed");
        assertThat(JsonPath.<List<String>>read(list, newest + ".answer")).containsExactly("Tudo bem.");
        assertThat(JsonPath.<List<Integer>>read(list, newest + ".tools.count")).containsExactly(0);
        assertThat(JsonPath.<List<String>>read(list, oldest + ".status")).containsExactly("cancelled");
        assertThat(JsonPath.<List<Integer>>read(list, oldest + ".tools.count")).containsExactly(1);
        assertThat(JsonPath.<List<Integer>>read(list, oldest + ".tools.failed")).containsExactly(1);
        assertThat(JsonPath.<List<List<String>>>read(list, oldest + ".tools.names")).containsExactly(List.of("get_order_status"));
        assertThat(JsonPath.<List<Integer>>read(list, oldest + ".input.images")).containsExactly(0);
        assertThat(JsonPath.<List<Integer>>read(list, newest + ".input.earlier_messages")).containsExactly(0);
        assertThat(JsonPath.<List<Integer>>read(list, oldest + ".input.earlier_messages")).containsExactly(0);
    }

    @Test
    void theListFiltersByAssistantAndPages() throws Exception {
        for (int i = 0; i < 3; i++) {
            model.enqueueText("ok " + i);
            chat("mensagem " + i).andExpect(status().isOk());
        }
        String first = mvc.perform(get("/playground/messages").param("assistant_id", "none").param("limit", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.has_more").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(first, "$.data[*].input.text")).containsExactly("mensagem 2", "mensagem 1");
        String last = JsonPath.read(first, "$.last_id");
        String second = mvc.perform(get("/playground/messages").param("assistant_id", "none").param("limit", "1").param("before", last))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(second, "$.data[*].input.text")).containsExactly("mensagem 0");

        String other = mvc.perform(get("/playground/messages").param("assistant_id", "asst_nobody")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Object>>read(other, "$.data")).isEmpty();
        mvc.perform(get("/playground/messages").param("before", "run_nope")).andExpect(status().isBadRequest());
        mvc.perform(get("/playground/messages").param("limit", "101")).andExpect(status().isBadRequest());
    }

    @Test
    void aLongInputIsCut() throws Exception {
        model.enqueueText("ok");
        chat("x".repeat(2100)).andExpect(status().isOk());
        String list = mvc.perform(get("/playground/messages").param("limit", "1")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(list, "$.data[0].input.text")).hasSize(2000);
        assertThat(JsonPath.<Boolean>read(list, "$.data[0].input.input_truncated")).isTrue();
    }

    @Test
    void aProgramsChatIsNotInThePlaygroundList() throws Exception {
        model.enqueueText("Olá, programa.");
        // The default key of the tests is a client key (AGENT_API_KEYS)
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"vindo de um programa\"}")).andExpect(status().isOk());
        model.enqueueText("Olá, tela.");
        chat("vindo da tela").andExpect(status().isOk());

        String list = mvc.perform(get("/playground/messages").param("limit", "100")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(list, "$.data[?(@.thread_id == '" + threadId + "')].input.text"))
                .containsExactly("vindo da tela");
    }
}
