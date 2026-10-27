package com.agentcore.api.v1;

import com.agentcore.runs.RunExpirationJob;
import com.agentcore.support.MutableClock;
import com.agentcore.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.exception.RateLimitException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;

import static com.agentcore.support.ContractValidator.assertList;
import static com.agentcore.support.ContractValidator.assertMatches;
import static com.agentcore.support.StubChatModel.call;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Every /v1 object, and every run status a client can observe at rest, against src/test/resources/contract. */
@SpringBootTest(properties = "agent.engine.max-tool-rounds=1")
@AutoConfigureMockMvc
@Import(ContractTest.ClockConfig.class)
class ContractTest {

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private MutableClock clock;
    @Autowired
    private RunExpirationJob expiration;

    private RunsApi api;
    private String assistantId;

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        api = new RunsApi(mvc);
        assistantId = api.assistant("\"metadata\":{\"team\":\"orders\"},\"temperature\":0.2");
    }

    private String body(org.springframework.test.web.servlet.RequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse().getContentAsString();
    }

    private String requiresAction(String threadId) throws Exception {
        model.enqueueToolCalls(call("call_contract", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        String runId = api.run(threadId, assistantId);
        api.awaitStatus(threadId, runId, "requires_action");
        return runId;
    }

    @Test
    void assistants() throws Exception {
        assertMatches("assistant", body(get("/v1/assistants/{id}", assistantId)));
        assertMatches("assistant", api.body(api.postJson("/v1/assistants", """
                {"id":"asst_from_export","object":"assistant","created_at":1700000000,"model":"stub:stub-model",
                 "tool_resources":{"code_interpreter":{"file_ids":[]}},"response_format":{"type":"json_object"}}""")));
        assertList("assistant", body(get("/v1/assistants").param("limit", "3")));
        assertMatches("assistant-deleted", body(delete("/v1/assistants/{id}", assistantId)));
    }

    @Test
    void threadsAndMessages() throws Exception {
        String thread = api.body(api.postJson("/v1/threads", "{\"metadata\":{\"channel\":\"web\"}}"));
        assertMatches("thread", thread);
        String threadId = JsonPath.read(thread, "$.id");

        assertMatches("message", api.body(api.postJson("/v1/threads/{t}/messages", "{\"role\":\"user\",\"content\":\"status do pedido A-1001?\"}", threadId)));
        model.enqueueText("Seu pedido foi enviado.");
        api.awaitStatus(threadId, api.run(threadId, assistantId), "completed");

        String messages = body(get("/v1/threads/{t}/messages", threadId));
        assertList("message", messages);
        assertMatches("message", body(get("/v1/threads/{t}/messages/{m}", threadId, JsonPath.read(messages, "$.data[0].id"))));
        assertList("message", body(get("/v1/threads/{t}/messages", threadId).param("after", (String) JsonPath.read(messages, "$.first_id"))));
        assertMatches("thread", body(get("/v1/threads/{t}", threadId)));
        assertMatches("thread-deleted", body(delete("/v1/threads/{t}", threadId)));
    }

    @Test
    void queuedRequiresActionAndCompleted() throws Exception {
        String threadId = api.thread();
        model.enqueueToolCalls(call("call_contract", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        String created = api.body(api.createRun(threadId, "{\"assistant_id\":\"" + assistantId + "\",\"metadata\":{\"k\":\"v\"}}"));
        assertMatches("run-queued", created);
        String runId = JsonPath.read(created, "$.id");

        assertMatches("run-requires_action", api.awaitStatus(threadId, runId, "requires_action"));

        model.enqueueText("Seu pedido foi enviado.");
        api.postJson("/v1/threads/{t}/runs/{r}/submit_tool_outputs",
                "{\"tool_outputs\":[{\"tool_call_id\":\"call_contract\",\"output\":\"shipped\"}]}", threadId, runId)
                .andExpect(status().isOk());
        assertMatches("run-completed", api.awaitStatus(threadId, runId, "completed"));
        assertList("run-completed", body(get("/v1/threads/{t}/runs", threadId)));
        assertMatches("run-queued", api.body(api.postJson("/v1/threads/runs",
                "{\"assistant_id\":\"" + assistantId + "\",\"thread\":{\"messages\":[{\"role\":\"user\",\"content\":\"oi\"}]}}")));
    }

    @Test
    void failedAndIncomplete() throws Exception {
        String threadId = api.thread();
        model.enqueueFailure(new RateLimitException("slow down"));
        assertMatches("run-failed", api.awaitStatus(threadId, api.run(threadId, assistantId), "failed"));

        model.enqueueToolCalls(call("c1", "get_current_datetime", "{}"));
        model.enqueueToolCalls(call("c2", "get_current_datetime", "{}"));
        assertMatches("run-incomplete", api.awaitStatus(threadId, api.run(threadId, assistantId), "incomplete"));
    }

    @Test
    void cancelledAndExpired() throws Exception {
        String threadId = api.thread();
        String cancelledId = requiresAction(threadId);
        assertMatches("run-cancelled", api.body(mvc.perform(post("/v1/threads/{t}/runs/{r}/cancel", threadId, cancelledId))));
        assertMatches("run-cancelled", api.getRun(threadId, cancelledId));

        String expiredId = requiresAction(threadId);
        clock.advance(Duration.ofSeconds(601));
        expiration.expireStale();
        assertMatches("run-expired", api.getRun(threadId, expiredId));
    }

    @Test
    void errors() throws Exception {
        String threadId = api.thread();
        String notFound = mvc.perform(get("/v1/threads/{t}/runs/{r}", threadId, "run_nao_existe"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertMatches("error", notFound);
        assertMatches("error", api.body(api.createRun(threadId, "{\"assistant_id\":\"" + assistantId + "\",\"stream\":true}")
                .andExpect(status().isBadRequest())));
    }
}
