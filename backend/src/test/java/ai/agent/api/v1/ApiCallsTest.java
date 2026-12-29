package ai.agent.api.v1;

import ai.agent.audit.ApiCallRecorder;
import ai.agent.audit.AuditContext;
import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditQuery;
import ai.agent.support.DefaultApiKeyMockMvc;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The calls of a program to the conversation routes, recorded as api_call events (never their bodies). */
@SpringBootTest(properties = "agent.engine.max-tool-rounds=1")
@AutoConfigureMockMvc
class ApiCallsTest {

    private static final String CLIENT = AuditContext.hash(DefaultApiKeyMockMvc.TEST_API_KEY);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private AuditLog audit;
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

    /** The thread's calls, oldest first, after writing the open groups. */
    private List<AuditEvent> calls(String threadId) {
        recorder.flushAll();
        return audit.query(new AuditQuery(threadId, null, null, AuditEvent.API_CALL, null, 500)).reversed();
    }

    private static String route(AuditEvent event) {
        return event.detail().get("method") + " " + event.detail().get("route");
    }

    @Test
    void aMessageAndARunOfV1AreTwoCallsAndTheRunOneHasTheRun() throws Exception {
        String threadId = api.thread();
        api.postJson("/v1/threads/{t}/messages", "{\"role\":\"user\",\"content\":\"e o pedido A-1002?\"}", threadId)
                .andExpect(status().isOk());
        model.enqueueText("Chega sexta.");
        String runId = api.run(threadId, assistantId);
        api.awaitStatus(threadId, runId, "completed");

        List<AuditEvent> calls = calls(threadId);
        assertThat(calls).extracting(ApiCallsTest::route).containsExactly(
                "POST /v1/threads", "POST /v1/threads/{thread_id}/messages", "POST /v1/threads/{thread_id}/runs",
                "GET /v1/threads/{thread_id}/runs/{run_id}");
        assertThat(calls.get(0).runId()).isNull();
        assertThat(calls.get(1).runId()).isNull();
        assertThat(calls.get(2).runId()).isEqualTo(runId);
        assertThat(calls.get(2).apiKeyHash()).isEqualTo(CLIENT);
        assertThat(calls.get(2).detail()).containsEntry("status", 200);
        assertThat(calls.get(3).detail()).containsEntry("run_status", "completed");
        assertThat(calls.toString()).doesNotContain("A-1002").doesNotContain(DefaultApiKeyMockMvc.TEST_API_KEY);
    }

    @Test
    void aRefusedRunIsRecordedWithItsStatusAndWithoutARun() throws Exception {
        String threadId = api.thread();
        model.enqueueToolCalls(call("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        String runId = api.run(threadId, assistantId);
        api.awaitStatus(threadId, runId, "requires_action");

        api.createRun(threadId, "{\"assistant_id\":\"" + assistantId + "\"}").andExpect(status().isBadRequest());

        AuditEvent refused = calls(threadId).stream()
                .filter(e -> e.detail().get("route").equals("/v1/threads/{thread_id}/runs"))
                .filter(e -> e.detail().get("status").equals(400)).findFirst().orElseThrow();
        assertThat(refused.runId()).isNull();
        assertThat(refused.outcome()).isEqualTo("400");
    }

    @Test
    void theToolOutputsAreNotInTheCall() throws Exception {
        String threadId = api.thread();
        model.enqueueToolCalls(call("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        String runId = api.run(threadId, assistantId);
        api.awaitStatus(threadId, runId, "requires_action");
        model.enqueueText("Chega sexta.");

        api.postJson("/v1/threads/{t}/runs/{r}/submit_tool_outputs",
                "{\"tool_outputs\":[{\"tool_call_id\":\"call_1\",\"output\":\"enviado, chega sexta\"}]}", threadId, runId)
                .andExpect(status().isOk());

        List<AuditEvent> calls = calls(threadId);
        assertThat(calls).extracting(ApiCallsTest::route)
                .contains("POST /v1/threads/{thread_id}/runs/{run_id}/submit_tool_outputs");
        assertThat(calls.toString()).doesNotContain("enviado, chega sexta").doesNotContain("A-1001");
    }

    @Test
    void aChatOfAProgramRecordsTheThreadAndTheRun() throws Exception {
        String threadId = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(),
                "$.conversation_id");
        model.enqueueText("Olá.");
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"oi do programa\"}")).andExpect(status().isOk());

        List<AuditEvent> calls = calls(threadId);
        assertThat(calls).extracting(ApiCallsTest::route).containsExactly("POST /threads", "POST /chat");
        assertThat(calls.get(1).runId()).startsWith("run_");
        assertThat(calls.toString()).doesNotContain("oi do programa");
    }

    @Test
    void thePlaygroundScreenAndTheListOfThreadsAreNotRecorded() throws Exception {
        String threadId = api.thread();
        mvc.perform(get("/v1/threads/{t}/messages", threadId).header("X-Agent-Client", "playground")).andExpect(status().isOk());
        mvc.perform(get("/threads")).andExpect(status().isOk());

        assertThat(calls(threadId)).extracting(ApiCallsTest::route).containsExactly("POST /v1/threads");
        assertThat(audit.query(new AuditQuery(null, null, null, AuditEvent.API_CALL, null, 500)))
                .noneMatch(e -> "/threads".equals(e.detail().get("route")) && "GET".equals(e.detail().get("method")));
    }
}
