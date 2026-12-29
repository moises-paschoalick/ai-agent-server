package ai.agent.api.v1;

import ai.agent.audit.ApiCallRecorder;
import ai.agent.audit.AuditContext;
import ai.agent.support.DefaultApiKeyMockMvc;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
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

import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api-runs: the runs that came from programs, with their entry and the hash of their key. */
@SpringBootTest(properties = {"agent.engine.max-tool-rounds=1"})
@AutoConfigureMockMvc
class ApiRunsTest {

    static final String PLAYGROUND_KEY = "playground-key-apiruns-012345678";

    @DynamicPropertySource
    static void playgroundKey(DynamicPropertyRegistry registry) {
        registry.add("agent.playground-key-file", () -> PlaygroundKeyFiles.write(PLAYGROUND_KEY));
    }
    private static final String CLIENT = AuditContext.hash(DefaultApiKeyMockMvc.TEST_API_KEY);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ApiCallRecorder recorder;

    private RunsApi api;
    private String assistantId;

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        api = new RunsApi(mvc);
        assistantId = api.assistant("");
    }

    private String list(String... params) throws Exception {
        var request = get("/api-runs").param("limit", "100");
        for (int i = 0; i < params.length; i += 2) {
            request = request.param(params[i], params[i + 1]);
        }
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String item(String list, String runId) {
        return "$.data[?(@.run_id == '" + runId + "')]";
    }

    @Test
    void aV1RunWithAToolAndAChatOfAProgramAreListedWithTheirEntryAndKey() throws Exception {
        String threadId = api.thread();
        model.enqueueToolCalls(call("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        String v1 = api.run(threadId, assistantId);
        api.awaitStatus(threadId, v1, "requires_action");

        String chatThread = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(), "$.conversation_id");
        model.enqueueText("Olá.");
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + chatThread + "\",\"prompt\":\"oi do programa\"}")).andExpect(status().isOk());

        String list = list();
        String run = item(list, v1);
        assertThat(JsonPath.<List<String>>read(list, run + ".entry")).containsExactly("v1");
        assertThat(JsonPath.<List<String>>read(list, run + ".caller")).containsExactly(CLIENT);
        assertThat(JsonPath.<List<Boolean>>read(list, run + ".playground_key")).containsExactly(false);
        assertThat(JsonPath.<List<String>>read(list, run + ".input.text")).containsExactly("status do pedido A-1001?");
        assertThat(JsonPath.<List<String>>read(list, run + ".status")).containsExactly("requires_action");
        assertThat(JsonPath.<List<List<String>>>read(list, run + ".tools.names")).containsExactly(List.of("get_order_status"));
        assertThat(JsonPath.<List<String>>read(list, "$.data[?(@.thread_id == '" + chatThread + "')].entry")).containsExactly("chat");
        assertThat(JsonPath.<List<String>>read(list, "$.data[?(@.thread_id == '" + chatThread + "')].input.text"))
                .containsExactly("oi do programa");
        assertThat(list).doesNotContain(DefaultApiKeyMockMvc.TEST_API_KEY);

        // Neither is in the playground list
        String playground = mvc.perform(get("/playground/messages").param("limit", "100")).andReturn().getResponse().getContentAsString();
        assertThat(playground).doesNotContain(v1).doesNotContain(chatThread);
    }

    @Test
    void aRunWithThePlaygroundKeyIsMarkedAndTheKeyFilterSeparatesThem() throws Exception {
        String threadId = api.thread();
        model.enqueueText("A caminho.");
        String created = api.body(mvc.perform(post("/v1/threads/{t}/runs", threadId).header(HttpHeaders.AUTHORIZATION, "Bearer " + PLAYGROUND_KEY)
                .contentType(MediaType.APPLICATION_JSON).content("{\"assistant_id\":\"" + assistantId + "\"}")).andExpect(status().isOk()));
        String sdk = JsonPath.read(created, "$.id");
        api.awaitStatus(threadId, sdk, "completed");
        String other = api.thread();
        model.enqueueText("Ok.");
        String client = api.run(other, assistantId);
        api.awaitStatus(other, client, "completed");

        String all = list();
        assertThat(JsonPath.<List<Boolean>>read(all, item(all, sdk) + ".playground_key")).containsExactly(true);
        String mine = list("caller", AuditContext.hash(PLAYGROUND_KEY));
        assertThat(JsonPath.<List<String>>read(mine, "$.data[*].run_id")).contains(sdk).doesNotContain(client);
        String clients = list("caller", CLIENT);
        assertThat(JsonPath.<List<String>>read(clients, "$.data[*].run_id")).contains(client).doesNotContain(sdk);
    }

    @Test
    void pagesAndRejectsAWrongLimitOrARunOfAnotherList() throws Exception {
        String threadId = api.thread();
        for (int i = 0; i < 3; i++) {
            model.enqueueText("ok " + i);
            String run = api.run(threadId, assistantId);
            api.awaitStatus(threadId, run, "completed");
        }
        String first = mvc.perform(get("/api-runs").param("assistant_id", assistantId).param("limit", "2"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Boolean>read(first, "$.has_more")).isTrue();
        String second = mvc.perform(get("/api-runs").param("assistant_id", assistantId).param("before", JsonPath.<String>read(first, "$.last_id")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(second, "$.data")).hasSize(1);

        String chatThread = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(), "$.conversation_id");
        model.enqueueText("Olá.");
        mvc.perform(post("/chat").header(HttpHeaders.AUTHORIZATION, "Bearer " + PLAYGROUND_KEY).contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + chatThread + "\",\"prompt\":\"da tela\"}")).andExpect(status().isOk());
        String playgroundRun = JsonPath.read(mvc.perform(get("/playground/messages").param("limit", "1"))
                .andReturn().getResponse().getContentAsString(), "$.data[0].run_id");

        mvc.perform(get("/api-runs").param("before", playgroundRun)).andExpect(status().isBadRequest());
        mvc.perform(get("/api-runs").param("limit", "0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api-runs").param("limit", "101")).andExpect(status().isBadRequest());
        mvc.perform(get("/api-runs").header(HttpHeaders.AUTHORIZATION, "")).andExpect(status().isUnauthorized());
    }

    @Test
    void aRunAfterSeveralMessagesCountsTheEarlierOnes() throws Exception {
        String threadId = api.thread();
        for (String text : List.of("e o A-1002?", "e o A-1003?")) {
            api.postJson("/v1/threads/{t}/messages", "{\"role\":\"user\",\"content\":\"" + text + "\"}", threadId).andExpect(status().isOk());
        }
        model.enqueueText("Todos a caminho.");
        String run = api.run(threadId, assistantId);
        api.awaitStatus(threadId, run, "completed");
        // After the answer, one more message and run: only that one
        api.postJson("/v1/threads/{t}/messages", "{\"role\":\"user\",\"content\":\"obrigado\"}", threadId).andExpect(status().isOk());
        model.enqueueText("De nada.");
        String next = api.run(threadId, assistantId);
        api.awaitStatus(threadId, next, "completed");

        String list = list();
        assertThat(JsonPath.<List<String>>read(list, item(list, run) + ".input.text")).containsExactly("e o A-1003?");
        assertThat(JsonPath.<List<Integer>>read(list, item(list, run) + ".input.earlier_messages")).containsExactly(2);
        // The screen reads the earlier ones from /v1, older than the input's message
        String inputId = JsonPath.<List<String>>read(list, item(list, run) + ".input.message_id").get(0);
        String earlier = api.body(mvc.perform(get("/v1/threads/{t}/messages", threadId).param("order", "desc").param("after", inputId)));
        assertThat(JsonPath.<List<String>>read(earlier, "$.data[0:2].content[0].text.value")).containsExactly("e o A-1002?", "status do pedido A-1001?");
        assertThat(JsonPath.<List<Integer>>read(list, item(list, next) + ".input.earlier_messages")).containsExactly(0);
    }

    private List<String> calls(String runId) throws Exception {
        recorder.flushAll();
        String body = api.body(mvc.perform(get("/api-runs/{r}/calls", runId)).andExpect(status().isOk()));
        List<String> methods = JsonPath.read(body, "$.data[*].method");
        List<String> routes = JsonPath.read(body, "$.data[*].route");
        List<Integer> counts = JsonPath.read(body, "$.data[*].count");
        return java.util.stream.IntStream.range(0, routes.size())
                .mapToObj(i -> methods.get(i) + " " + routes.get(i) + (counts.get(i) > 1 ? " x" + counts.get(i) : ""))
                .toList();
    }

    @Test
    void theCallsOfARunComeInOrderAndThoseOfThePreviousRunStayOut() throws Exception {
        String threadId = api.thread();
        api.postJson("/v1/threads/{t}/messages", "{\"role\":\"user\",\"content\":\"segunda\"}", threadId).andExpect(status().isOk());
        model.enqueueToolCalls(call("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        String first = api.run(threadId, assistantId);
        api.runStatus(threadId, first);
        api.awaitStatus(threadId, first, "requires_action");
        model.enqueueText("Chega sexta.");
        api.postJson("/v1/threads/{t}/runs/{r}/submit_tool_outputs",
                "{\"tool_outputs\":[{\"tool_call_id\":\"call_1\",\"output\":\"enviado\"}]}", threadId, first)
                .andExpect(status().isOk());

        assertThat(calls(first)).startsWith("POST /v1/threads", "POST /v1/threads/{thread_id}/messages",
                "POST /v1/threads/{thread_id}/runs").contains("POST /v1/threads/{thread_id}/runs/{run_id}/submit_tool_outputs");
        List<String> firstCalls = calls(first);
        assertThat(firstCalls.get(3)).startsWith("GET /v1/threads/{thread_id}/runs/{run_id} x");
        assertThat(firstCalls.get(4)).isEqualTo("POST /v1/threads/{thread_id}/runs/{run_id}/submit_tool_outputs");

        api.awaitStatus(threadId, first, "completed");
        mvc.perform(get("/v1/threads/{t}/messages", threadId)).andExpect(status().isOk());
        api.postJson("/v1/threads/{t}/messages", "{\"role\":\"user\",\"content\":\"terceira\"}", threadId).andExpect(status().isOk());
        model.enqueueText("Ok.");
        String second = api.run(threadId, assistantId);
        api.awaitStatus(threadId, second, "completed");

        assertThat(calls(first)).endsWith("GET /v1/threads/{thread_id}/messages")
                .doesNotContain("POST /v1/threads/{thread_id}/messages x2");
        assertThat(calls(first).stream().filter(c -> c.equals("POST /v1/threads/{thread_id}/messages"))).as(calls(first).toString()).hasSize(1);

        List<String> secondCalls = calls(second);
        assertThat(secondCalls).startsWith("POST /v1/threads/{thread_id}/messages", "POST /v1/threads/{thread_id}/runs");
        assertThat(secondCalls).doesNotContain("GET /v1/threads/{thread_id}/messages", "POST /v1/threads", "POST /v1/threads/{thread_id}/runs/{run_id}/submit_tool_outputs");
    }

    @Test
    void theCallsOfAPlaygroundRunAreNotFoundAndNeedTheKey() throws Exception {
        String threadId = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(), "$.conversation_id");
        model.enqueueText("Olá.");
        mvc.perform(post("/chat").header(HttpHeaders.AUTHORIZATION, "Bearer " + PLAYGROUND_KEY).contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"oi\"}")).andExpect(status().isOk());
        String runId = JsonPath.read(api.body(mvc.perform(get("/v1/threads/{t}/runs", threadId))), "$.data[0].id");

        mvc.perform(get("/api-runs/{r}/calls", runId)).andExpect(status().isNotFound());
        mvc.perform(get("/api-runs/{r}/calls", "run_nope")).andExpect(status().isNotFound());
        mvc.perform(get("/api-runs/{r}/calls", runId).header(HttpHeaders.AUTHORIZATION, "")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api-runs/{r}/timeline", runId)).andExpect(status().isNotFound());
        mvc.perform(get("/api-runs/{r}/timeline", "run_nope")).andExpect(status().isNotFound());
        mvc.perform(get("/api-runs/{r}/timeline", runId).header(HttpHeaders.AUTHORIZATION, "")).andExpect(status().isUnauthorized());
    }

    private String timeline(String runId) throws Exception {
        recorder.flushAll();
        return api.body(mvc.perform(get("/api-runs/{r}/timeline", runId)).andExpect(status().isOk()));
    }

    private static long millis(String instant) {
        return java.time.Instant.parse(instant).toEpochMilli();
    }

    @Test
    void theTimelineOfARunWithAServerToolHasTheModelCallsAndTheToolInOrder() throws Exception {
        String withClock = JsonPath.read(api.body(api.postJson("/v1/assistants", """
                {"model":"stub:stub-model","instructions":"Diga a hora.",
                 "tools":[{"type":"function","function":{"name":"get_current_datetime"}}]}""").andExpect(status().isOk())), "$.id");
        String threadId = api.thread();
        model.enqueueToolCalls(call("c1", "get_current_datetime", "{}"));
        model.enqueueText("São 10h.");
        String runId = api.run(threadId, withClock);
        api.awaitStatus(threadId, runId, "completed");

        String body = timeline(runId);
        assertThat(JsonPath.<String>read(body, "$.object")).isEqualTo("api_run.timeline");
        assertThat(JsonPath.<List<String>>read(body, "$.server[*].kind")).containsExactly("model", "tool", "model");
        assertThat(JsonPath.<String>read(body, "$.server[1].tool_kind")).isEqualTo("system");
        assertThat(JsonPath.<String>read(body, "$.server[1].name")).isEqualTo("get_current_datetime");
        List<Integer> latencies = JsonPath.read(body, "$.server[*].latency_ms");
        assertThat(latencies).doesNotContainNull();
        Integer ttft = JsonPath.read(body, "$.server[0].ttft_ms");
        assertThat(ttft).isNotNull().isLessThanOrEqualTo(latencies.get(0));
        List<String> starts = JsonPath.read(body, "$.server[*].start");
        assertThat(millis(starts.get(1))).isGreaterThanOrEqualTo(millis(starts.get(0)) + latencies.get(0) - 1);
        assertThat(JsonPath.<List<String>>read(body, "$.calls[*].route")).contains("/v1/threads/{thread_id}/runs");
        assertThat(millis(JsonPath.read(body, "$.start"))).isLessThanOrEqualTo(millis(starts.get(0)));
        assertThat(millis(JsonPath.read(body, "$.end"))).isGreaterThanOrEqualTo(millis(starts.get(2)) + latencies.get(2));
    }

    @Test
    void aClientToolWaitsForTheProgramAndEndsWhenItSendsTheResults() throws Exception {
        String threadId = api.thread();
        model.enqueueToolCalls(call("c1", "get_order_status", "{\"order_id\":\"A-1001\"}"),
                call("c2", "get_order_status", "{\"order_id\":\"A-1002\"}"));
        String runId = api.run(threadId, assistantId);
        api.awaitStatus(threadId, runId, "requires_action");

        String waiting = timeline(runId);
        assertThat(JsonPath.<List<String>>read(waiting, "$.server[?(@.kind == 'tool')].tool_kind")).containsExactly("client", "client");
        assertThat(JsonPath.<List<Boolean>>read(waiting, "$.server[?(@.kind == 'tool')].waiting")).containsExactly(true, true);
        assertThat(JsonPath.<List<Object>>read(waiting, "$.server[?(@.kind == 'tool')].latency_ms")).containsOnlyNulls();

        Thread.sleep(30);
        model.enqueueText("Enviados.");
        api.postJson("/v1/threads/{t}/runs/{r}/submit_tool_outputs", """
                {"tool_outputs":[{"tool_call_id":"c1","output":"enviado"},{"tool_call_id":"c2","output":"enviado"}]}""",
                threadId, runId).andExpect(status().isOk());
        api.awaitStatus(threadId, runId, "completed");

        String sent = timeline(runId);
        assertThat(JsonPath.<List<Boolean>>read(sent, "$.server[?(@.kind == 'tool')].waiting")).containsExactly(false, false);
        List<Integer> waits = JsonPath.read(sent, "$.server[?(@.kind == 'tool')].latency_ms");
        assertThat(waits).doesNotContainNull().allMatch(w -> w >= 30);
        List<String> toolStarts = JsonPath.read(sent, "$.server[?(@.kind == 'tool')].start");
        assertThat(millis(toolStarts.get(0)) + waits.get(0)).isEqualTo(millis(toolStarts.get(1)) + waits.get(1));
        String submitted = JsonPath.<List<String>>read(sent,
                "$.calls[?(@.route == '/v1/threads/{thread_id}/runs/{run_id}/submit_tool_outputs')].at").get(0);
        assertThat(millis(toolStarts.get(0)) + waits.get(0)).isEqualTo(millis(submitted));
    }
}
