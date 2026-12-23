package ai.agent.audit;

import ai.agent.support.DefaultApiKeyMockMvc;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuditTrailTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private AuditLog audit;

    @BeforeEach
    void reset() {
        model.reset();
    }

    private String post(String path, String json) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                        .contentType(MediaType.APPLICATION_JSON).content(json == null ? "" : json))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** The thread's events oldest first, without the program's calls (ApiCallsTest covers those). */
    private List<AuditEvent> events(String threadId) {
        return audit.query(new AuditQuery(threadId, null, null, null, null, AuditQuery.MAX_LIMIT)).reversed().stream()
                .filter(e -> !AuditEvent.API_CALL.equals(e.type()))
                .toList();
    }

    @Test
    void aConversationWithASystemToolLeavesCallsAndToolWithoutTheText() throws Exception {
        String thread = JsonPath.read(post("/threads", null), "$.conversation_id");
        // long values: a short one like "123" can show up by chance in an id, a timestamp or a latency
        model.enqueueToolCalls(new TokenUsage(20, 5), call("call_1", "calculate", "{\"expression\":\"48151623*7\"}"));
        model.enqueueText("O resultado é 337061361.", new TokenUsage(30, 8));

        post("/chat", "{\"conversation_id\":\"" + thread + "\",\"prompt\":\"meu CPF é 52998224725, quanto é 48151623*7?\"}");

        // The message is a playground run: its status changes are recorded around the calls
        List<AuditEvent> all = events(thread);
        assertThat(all).extracting(AuditEvent::type)
                .containsExactly(AuditEvent.RUN_STATUS, AuditEvent.LLM_CALL, AuditEvent.TOOL_CALL, AuditEvent.LLM_CALL, AuditEvent.RUN_STATUS);
        assertThat(all).allSatisfy(e -> assertThat(e.runId()).startsWith("run_"));
        List<AuditEvent> events = all.subList(1, 4);
        assertThat(events.get(0)).satisfies(e -> {
            assertThat(e.model()).isEqualTo("stub:stub-model");
            assertThat(e.latencyMs()).isNotNegative();
            assertThat(e.promptTokens()).isEqualTo(20);
            assertThat(e.totalTokens()).isEqualTo(25);
            assertThat(e.outcome()).isEqualTo("tool_call");
        });
        assertThat(events.get(1)).satisfies(e -> {
            assertThat(e.toolName()).isEqualTo("calculate");
            assertThat(e.outcome()).isEqualTo("system");
            assertThat(e.latencyMs()).isNotNull();
        });
        assertThat(events.get(2).outcome()).isEqualTo("message");
        assertThat(all).extracting(AuditEvent::apiKeyHash).containsOnly(AuditContext.hash(DefaultApiKeyMockMvc.TEST_API_KEY));

        String json = JsonMapper.builder().build().writeValueAsString(all);
        assertThat(json).doesNotContain("48151623").doesNotContain("52998224725").doesNotContain("CPF").doesNotContain("337061361")
                .doesNotContain(DefaultApiKeyMockMvc.TEST_API_KEY);
    }

    @Test
    void eventsOutliveTheThread() throws Exception {
        String thread = JsonPath.read(post("/threads", null), "$.conversation_id");
        model.enqueueText("oi");
        post("/chat", "{\"conversation_id\":\"" + thread + "\",\"prompt\":\"oi\"}");

        mvc.perform(delete("/threads/{id}", thread)).andExpect(status().isOk());

        assertThat(events(thread)).extracting(AuditEvent::type)
                .containsExactly(AuditEvent.RUN_STATUS, AuditEvent.LLM_CALL, AuditEvent.RUN_STATUS, AuditEvent.THREAD_DELETED);
    }

    @Test
    void assistantAndToolChangesAreRecorded() throws Exception {
        String id = JsonPath.read(post("/v1/assistants", "{\"model\":\"stub:stub-model\",\"name\":\"a\"}"), "$.id");
        post("/v1/assistants/" + id, "{\"name\":\"b\"}");
        mvc.perform(delete("/v1/assistants/{id}", id)).andExpect(status().isOk());

        assertThat(audit.query(new AuditQuery(null, null, id, null, null, 50)).reversed()).extracting(AuditEvent::type)
                .containsExactly("assistant_created", "assistant_updated", "assistant_deleted");
    }

    @Test
    void aRunLeavesItsStatusChanges() throws Exception {
        String assistant = JsonPath.read(post("/v1/assistants", "{\"model\":\"stub:stub-model\"}"), "$.id");
        String thread = JsonPath.read(post("/v1/threads", "{\"messages\":[{\"role\":\"user\",\"content\":\"oi\"}]}"), "$.id");
        model.enqueueText("olá", new TokenUsage(3, 2));
        String run = JsonPath.read(post("/v1/threads/" + thread + "/runs", "{\"assistant_id\":\"" + assistant + "\"}"), "$.id");

        org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(5)).until(() ->
                audit.query(new AuditQuery(null, run, null, AuditEvent.RUN_STATUS, null, 50)).stream()
                        .anyMatch(e -> "completed".equals(e.outcome())));

        List<AuditEvent> statuses = audit.query(new AuditQuery(null, run, null, AuditEvent.RUN_STATUS, null, 50)).reversed();
        assertThat(statuses).extracting(AuditEvent::outcome).containsExactly("queued", "in_progress", "completed");
        assertThat(statuses.getLast().totalTokens()).isEqualTo(5);
        assertThat(audit.query(new AuditQuery(null, run, null, AuditEvent.LLM_CALL, null, 50)))
                .singleElement().extracting(AuditEvent::apiKeyHash).isEqualTo(AuditContext.hash(DefaultApiKeyMockMvc.TEST_API_KEY));
    }
}
