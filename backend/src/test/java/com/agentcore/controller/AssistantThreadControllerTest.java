package com.agentcore.controller;

import com.agentcore.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.SystemMessage;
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

import static com.agentcore.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /chat with an assistant per message (threads belong to none, as in OpenAI), and the thread summaries. */
@SpringBootTest
@AutoConfigureMockMvc
class AssistantThreadControllerTest {

    private static final String WEATHER_TOOL = "{\"type\":\"function\",\"function\":{\"name\":\"get_weather\","
            + "\"description\":\"Weather\",\"parameters\":{\"type\":\"object\",\"properties\":{\"city\":{\"type\":\"string\"}},"
            + "\"required\":[\"city\"]}}}";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        putJson("/system-prompt", "{\"system_prompt\":\"Prompt global.\"}");
    }

    @AfterEach
    void restoreGlobals() throws Exception {
        putJson("/system-prompt", "{\"system_prompt\":\"\"}");
        putJson("/model", "{\"model\":\"\"}");
    }

    private ResultActions postJson(String path, String json, Object... vars) throws Exception {
        return mvc.perform(post(path, vars).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private void putJson(String path, String json) throws Exception {
        mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isOk());
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private String assistant(String instructions, String model, String tools) throws Exception {
        String json = "{\"name\":\"Teste\",\"model\":\"" + model + "\",\"instructions\":\"" + instructions
                + "\",\"temperature\":0.3,\"tools\":[" + tools + "]}";
        return JsonPath.read(body(postJson("/v1/assistants", json).andExpect(status().isOk())), "$.id");
    }

    private String thread() throws Exception {
        return JsonPath.read(body(mvc.perform(post("/threads")).andExpect(status().isOk())), "$.conversation_id");
    }

    private ResultActions chat(String threadId, String prompt, String assistantId) throws Exception {
        return postJson("/chat", "{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"" + prompt + "\""
                + (assistantId == null ? "" : ",\"assistant_id\":\"" + assistantId + "\"") + "}");
    }

    private static List<String> toolNames(dev.langchain4j.model.chat.request.ChatRequest request) {
        return request.toolSpecifications().stream().map(ToolSpecification::name).toList();
    }

    @Test
    void threadsBelongToNoAssistant() throws Exception {
        String threadId = thread();
        mvc.perform(get("/v1/threads/{id}", threadId)).andExpect(jsonPath("$.metadata").isEmpty());
    }

    @Test
    void unknownAssistantReturns404AndRecordsNothing() throws Exception {
        String threadId = thread();

        chat(threadId, "oi", "asst_naoexiste")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("asst_naoexiste")));

        assertThat(model.calls()).isZero();
        mvc.perform(get("/threads/{id}/history", threadId)).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void chatUsesPromptModelAndToolsOfTheAssistant() throws Exception {
        String assistantId = assistant("Você testa o sistema", "stub:outro", WEATHER_TOOL);
        model.enqueueText("ok");

        chat(thread(), "oi", assistantId).andExpect(status().isOk()).andExpect(jsonPath("$.content").value("ok"));

        var request = model.lastRequest();
        assertThat(((SystemMessage) request.messages().getFirst()).text()).isEqualTo("Você testa o sistema");
        assertThat(model.lastModelName()).isEqualTo("outro");
        assertThat(request.parameters().temperature()).isEqualTo(0.3);
        // the global catalog (get_order_status, list_orders...) is not offered
        assertThat(toolNames(request)).containsExactlyInAnyOrder("get_weather", "calculate", "convert_timezone", "date_calc", "get_current_datetime");
    }

    @Test
    void toolResultKeepsTheAssistantOfTheTurn() throws Exception {
        String threadId = thread();
        model.enqueueToolCalls(call("call_1", "get_weather", "{\"city\":\"Campinas\"}"));
        chat(threadId, "tempo?", assistant("Você testa o sistema", "stub:stub-model", WEATHER_TOOL)).andExpect(jsonPath("$.type").value("tool_call")).andExpect(jsonPath("$.tool").value("get_weather"));

        model.enqueueText("Faz 25 graus.");
        postJson("/tools/result", "{\"conversation_id\":\"" + threadId + "\",\"tool_name\":\"get_weather\",\"tool_output\":\"25\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Faz 25 graus."));

        assertThat(((SystemMessage) model.lastRequest().messages().getFirst()).text()).isEqualTo("Você testa o sistema");
    }

    @Test
    void editsApplyToTheNextMessage() throws Exception {
        String assistantId = assistant("Primeira versão", "stub:stub-model", "");
        String threadId = thread();
        model.enqueueText("a");
        chat(threadId, "um", assistantId).andExpect(status().isOk());

        postJson("/v1/assistants/{id}", "{\"instructions\":\"Segunda versão\"}", assistantId).andExpect(status().isOk());
        model.enqueueText("b");
        chat(threadId, "dois", assistantId).andExpect(status().isOk());

        assertThat(((SystemMessage) model.lastRequest().messages().getFirst()).text()).isEqualTo("Segunda versão");
    }

    @Test
    void oneThreadCanTalkToSeveralAssistants() throws Exception {
        String first = assistant("Sou o primeiro", "stub:stub-model", "");
        String second = assistant("Sou o segundo", "stub:stub-model", "");
        String threadId = thread();

        model.enqueueText("um");
        chat(threadId, "oi", first).andExpect(status().isOk());
        model.enqueueText("dois");
        chat(threadId, "e agora?", second).andExpect(status().isOk());

        var request = model.lastRequest();
        assertThat(((SystemMessage) request.messages().getFirst()).text()).isEqualTo("Sou o segundo");
        assertThat(request.messages()).hasSize(4); // system + the whole history of the thread
        mvc.perform(get("/v1/threads/{id}/messages", threadId))
                .andExpect(jsonPath("$.data[0].assistant_id").value(second))
                .andExpect(jsonPath("$.data[2].assistant_id").value(first));
    }

    @Test
    void assistantDeletedDuringAToolCallReturns404() throws Exception {
        String assistantId = assistant("Você testa o sistema", "stub:stub-model", WEATHER_TOOL);
        String threadId = thread();
        model.enqueueToolCalls(call("call_1", "get_weather", "{\"city\":\"Campinas\"}"));
        chat(threadId, "tempo?", assistantId).andExpect(jsonPath("$.type").value("tool_call"));
        mvc.perform(delete("/v1/assistants/{id}", assistantId)).andExpect(status().isOk());

        postJson("/tools/result", "{\"conversation_id\":\"" + threadId + "\",\"tool_name\":\"get_weather\",\"tool_output\":\"25\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString(assistantId)));
        assertThat(model.calls()).isEqualTo(1);
    }

    @Test
    void declaredSystemToolKeepsItsShapeAndRunsOnTheServerInModeAll() throws Exception {
        String created = body(postJson("/v1/assistants", "{\"model\":\"stub:stub-model\",\"tools\":["
                + "{\"type\":\"function\",\"function\":{\"name\":\"calculate\"}}]}").andExpect(status().isOk()));
        assertThat(JsonPath.<Object>read(created, "$.tools[0].function.parameters")).isNull();
        String assistantId = JsonPath.read(created, "$.id");
        model.enqueueToolCalls(call("call_1", "calculate", "{\"expression\":\"2+2\"}"));
        model.enqueueText("4");

        chat(thread(), "2+2?", assistantId).andExpect(status().isOk()).andExpect(jsonPath("$.type").value("message"));

        assertThat(toolNames(model.requests().getFirst()))
                .containsExactlyInAnyOrder("calculate", "convert_timezone", "date_calc", "get_current_datetime");
    }

    @Test
    void threadWithoutAssistantKeepsTheGlobalSettings() throws Exception {
        assistant("Você testa o sistema", "stub:outro", WEATHER_TOOL);
        String threadId = thread();
        putJson("/model", "{\"model\":\"stub:global\"}");
        model.enqueueText("ok");

        chat(threadId, "oi", null).andExpect(status().isOk());

        assertThat(((SystemMessage) model.lastRequest().messages().getFirst()).text()).isEqualTo("Prompt global.");
        assertThat(model.lastModelName()).isEqualTo("global");
        assertThat(toolNames(model.lastRequest())).contains("get_order_status");
    }

    @Test
    void summariesOfFrontAndV1Threads() throws Exception {
        String assistantId = assistant("Você testa o sistema", "stub:stub-model", "");
        String empty = thread();
        String front = thread();
        model.enqueueText("Faz sol.");
        chat(front, "qual o tempo em Campinas?", assistantId).andExpect(status().isOk());

        // a /v1 thread answered by a run of the assistant
        String v1 = JsonPath.read(body(postJson("/v1/threads", "{\"messages\":[{\"role\":\"user\",\"content\":\"" + "x".repeat(100) + "\"}]}")),
                "$.id");
        model.enqueueText("feito");
        String runId = JsonPath.read(body(postJson("/v1/threads/{t}/runs", "{\"assistant_id\":\"" + assistantId + "\"}", v1)), "$.id");
        for (int i = 0; i < 100 && !"completed".equals(JsonPath.read(body(mvc.perform(get("/v1/threads/{t}/runs/{r}", v1, runId))), "$.status")); i++) {
            Thread.sleep(20);
        }

        String summaries = body(mvc.perform(get("/threads/summaries")).andExpect(status().isOk()));
        assertThat(JsonPath.<Object>read(summaries, "$[?(@.conversation_id=='" + front + "')].assistant_id").toString()).contains(assistantId);
        assertThat(JsonPath.<Object>read(summaries, "$[?(@.conversation_id=='" + front + "')].title").toString()).contains("qual o tempo em Campinas?");
        assertThat(JsonPath.<Object>read(summaries, "$[?(@.conversation_id=='" + front + "')].message_count").toString()).isEqualTo("[2]");
        assertThat(JsonPath.<Object>read(summaries, "$[?(@.conversation_id=='" + v1 + "')].assistant_id").toString()).contains(assistantId);
        assertThat(JsonPath.<List<String>>read(summaries, "$[?(@.conversation_id=='" + v1 + "')].title").getFirst()).hasSize(80);
        assertThat(JsonPath.<Object>read(summaries, "$[?(@.conversation_id=='" + empty + "')].title").toString()).isEqualTo("[null]");
        assertThat(JsonPath.<Object>read(summaries, "$[?(@.conversation_id=='" + empty + "')].message_count").toString()).isEqualTo("[0]");
        assertThat(JsonPath.<Object>read(summaries, "$[?(@.conversation_id=='" + empty + "')].assistant_id").toString()).isEqualTo("[null]");
        long createdAt = JsonPath.<List<Number>>read(summaries, "$[?(@.conversation_id=='" + empty + "')].created_at").getFirst().longValue();
        long lastActivity = JsonPath.<List<Number>>read(summaries, "$[?(@.conversation_id=='" + empty + "')].last_activity_at").getFirst().longValue();
        assertThat(lastActivity).isEqualTo(createdAt);

        List<Number> activity = JsonPath.read(summaries, "$[*].last_activity_at");
        assertThat(activity).isSortedAccordingTo((a, b) -> Long.compare(b.longValue(), a.longValue()));

        // the plain list keeps its contract
        mvc.perform(get("/threads")).andExpect(jsonPath("$", hasItem(front))).andExpect(jsonPath("$", not(hasItem("summaries"))));
        mvc.perform(get("/threads/summaries")).andExpect(jsonPath("$", not(hasSize(0))));
    }
}
