package ai.agent.api.v1;

import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.support.StubChatModel;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.UserMessage;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.concurrent.CountDownLatch;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "agent.engine.max-tool-rounds=1")
@AutoConfigureMockMvc
class RunsControllerTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ConversationStore conversations;

    private RunsApi api;
    private String assistantId;
    private String threadId;

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        api = new RunsApi(mvc);
        assistantId = api.assistant("");
        threadId = api.thread();
    }

    private String requireAction() throws Exception {
        model.enqueueToolCalls(new TokenUsage(4, 6), call("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        String runId = api.run(threadId, assistantId);
        api.awaitStatus(threadId, runId, "requires_action");
        return runId;
    }

    private String submit(String runId, String outputsJson) throws Exception {
        return api.body(api.postJson("/v1/threads/{t}/runs/{r}/submit_tool_outputs", "{\"tool_outputs\":" + outputsJson + "}", threadId, runId));
    }

    @Test
    void runIsCreatedQueuedAndCompletesWithUsageAndMessage() throws Exception {
        model.enqueueText("Seu pedido está a caminho.", new TokenUsage(3, 4));

        api.createRun(threadId, "{\"assistant_id\":\"" + assistantId + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(matchesPattern("^run_[A-Za-z0-9]{24}$")))
                .andExpect(jsonPath("$.object").value("thread.run"))
                .andExpect(jsonPath("$.status").value("queued"))
                .andExpect(jsonPath("$.thread_id").value(threadId))
                .andExpect(jsonPath("$.assistant_id").value(assistantId))
                .andExpect(jsonPath("$.usage").isEmpty())
                .andExpect(jsonPath("$.max_prompt_tokens").isEmpty())
                .andExpect(jsonPath("$.max_completion_tokens").isEmpty())
                .andExpect(jsonPath("$.truncation_strategy.type").value("auto"))
                .andExpect(jsonPath("$.truncation_strategy.last_messages").isEmpty())
                .andExpect(jsonPath("$.response_format").value("auto"));

        String runId = JsonPath.read(api.body(mvc.perform(get("/v1/threads/{t}/runs", threadId))), "$.first_id");
        String run = api.awaitStatus(threadId, runId, "completed");

        assertThat((Integer) JsonPath.read(run, "$.usage.total_tokens")).isEqualTo(7);
        assertThat((Object) JsonPath.read(run, "$.required_action")).isNull();
        assertThat((Object) JsonPath.read(run, "$.last_error")).isNull();
        assertThat((Object) JsonPath.read(run, "$.incomplete_details")).isNull();
        assertThat((Object) JsonPath.read(run, "$.started_at")).isNotNull();
        assertThat((Object) JsonPath.read(run, "$.completed_at")).isNotNull();
        assertThat((String) JsonPath.read(run, "$.tool_choice")).isEqualTo("auto");

        mvc.perform(get("/v1/threads/{t}/messages", threadId).param("limit", "2"))
                .andExpect(jsonPath("$.data[0].content[0].text.value").value("Seu pedido está a caminho."))
                .andExpect(jsonPath("$.data[0].run_id").value(runId))
                .andExpect(jsonPath("$.data[0].assistant_id").value(assistantId));
    }

    @Test
    void clientToolCycleSumsUsage() throws Exception {
        String runId = requireAction();
        String waiting = api.getRun(threadId, runId);
        assertThat((String) JsonPath.read(waiting, "$.required_action.type")).isEqualTo("submit_tool_outputs");
        assertThat((String) JsonPath.read(waiting, "$.required_action.submit_tool_outputs.tool_calls[0].id")).isEqualTo("call_1");
        assertThat((String) JsonPath.read(waiting, "$.required_action.submit_tool_outputs.tool_calls[0].type")).isEqualTo("function");
        assertThat((String) JsonPath.read(waiting, "$.required_action.submit_tool_outputs.tool_calls[0].function.name")).isEqualTo("get_order_status");
        assertThat((String) JsonPath.read(waiting, "$.required_action.submit_tool_outputs.tool_calls[0].function.arguments"))
                .isEqualTo("{\"order_id\":\"A-1001\"}");
        assertThat((Object) JsonPath.read(waiting, "$.usage")).isNull();
        assertThat((Object) JsonPath.read(waiting, "$.expires_at")).isNotNull();

        model.enqueueText("Seu pedido foi enviado.", new TokenUsage(5, 15));
        String submitted = submit(runId, "[{\"tool_call_id\":\"call_1\",\"output\":\"shipped\"}]");
        assertThat((String) JsonPath.read(submitted, "$.status")).isIn("queued", "in_progress", "completed");

        String done = api.awaitStatus(threadId, runId, "completed");
        assertThat((Integer) JsonPath.read(done, "$.usage.total_tokens")).isEqualTo(30);
        assertThat(((ToolExecutionResultMessage) model.requests().get(1).messages().getLast()).text()).isEqualTo("shipped");
        mvc.perform(get("/v1/threads/{t}/messages", threadId).param("limit", "2"))
                .andExpect(jsonPath("$.data[0].content[0].text.value").value("Seu pedido foi enviado."));
    }

    @Test
    void submitRules() throws Exception {
        model.enqueueToolCalls(call("call_a", "get_order_status", "{\"order_id\":\"A\"}"),
                call("call_b", "get_order_status", "{\"order_id\":\"B\"}"));
        String runId = api.run(threadId, assistantId);
        String waiting = api.awaitStatus(threadId, runId, "requires_action");
        assertThat((List<?>) JsonPath.read(waiting, "$.required_action.submit_tool_outputs.tool_calls")).hasSize(2);

        api.postJson("/v1/threads/{t}/runs/{r}/submit_tool_outputs", "{\"tool_outputs\":[{\"tool_call_id\":\"call_a\",\"output\":\"x\"}]}", threadId, runId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Expected tool outputs for call ids [call_a, call_b], got [call_a]."));
        api.postJson("/v1/threads/{t}/runs/{r}/submit_tool_outputs",
                        "{\"tool_outputs\":[{\"tool_call_id\":\"call_a\",\"output\":null},{\"tool_call_id\":\"call_b\",\"output\":\"\"}]}", threadId, runId)
                .andExpect(status().isBadRequest());
        assertThat(api.runStatus(threadId, runId)).isEqualTo("requires_action");

        model.enqueueText("ok");
        api.postJson("/v1/threads/{t}/runs/{r}/submit_tool_outputs",
                        "{\"tool_outputs\":[{\"tool_call_id\":\"call_b\",\"output\":\"\"},{\"tool_call_id\":\"call_a\",\"output\":\"x\"}]}", threadId, runId)
                .andExpect(status().isOk());
        api.awaitStatus(threadId, runId, "completed");

        api.postJson("/v1/threads/{t}/runs/{r}/submit_tool_outputs", "{\"tool_outputs\":[]}", threadId, runId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Runs in status \"completed\" do not accept tool outputs."));
    }

    @Test
    void cancelInRequiresActionClosesThePendingCall() throws Exception {
        String runId = requireAction();

        api.postJson("/v1/threads/{t}/runs/{r}/cancel", "", threadId, runId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cancelled"))
                .andExpect(jsonPath("$.cancelled_at").isNumber());

        assertThat(conversations.messages(threadId)).filteredOn(m -> m.role() == StoredMessage.Role.TOOL)
                .extracting(StoredMessage::content).containsExactly("Tool call cancelled.");
        api.postJson("/v1/threads/{t}/runs/{r}/cancel", "", threadId, runId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Cannot cancel run with status 'cancelled'."));
    }

    @Test
    void cancelWhileTheModelRunsDiscardsTheAnswer() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        model.enqueueBlockingText(release, "tarde demais");
        String runId = api.run(threadId, assistantId);
        api.awaitStatus(threadId, runId, "in_progress");

        api.postJson("/v1/threads/{t}/runs/{r}/cancel", "", threadId, runId)
                .andExpect(jsonPath("$.status").value("cancelling"));
        release.countDown();
        api.awaitStatus(threadId, runId, "cancelled");

        assertThat(conversations.messages(threadId)).extracting(StoredMessage::content).doesNotContain("tarde demais");
    }

    @Test
    void incompleteAndFailedRuns() throws Exception {
        model.enqueueToolCalls(call("c1", "get_current_datetime", "{}"));
        model.enqueueToolCalls(call("c2", "get_current_datetime", "{}"));
        String incomplete = api.awaitStatus(threadId, api.run(threadId, assistantId), "incomplete");
        assertThat((String) JsonPath.read(incomplete, "$.incomplete_details.reason")).isEqualTo("max_tool_rounds");

        model.enqueueFailure(new RateLimitException("slow down"));
        String failedId = api.run(threadId, assistantId);
        String failed = api.awaitStatus(threadId, failedId, "failed");
        assertThat((String) JsonPath.read(failed, "$.last_error.code")).isEqualTo("rate_limit_exceeded");
        assertThat((Object) JsonPath.read(failed, "$.failed_at")).isNotNull();
    }

    @Test
    void effectiveInstructionsAndOnlyAssistantTools() throws Exception {
        model.enqueueText("ok");
        String runId = JsonPath.read(api.body(api.createRun(threadId,
                "{\"assistant_id\":\"" + assistantId + "\",\"additional_instructions\":\"Responda em uma frase.\"}")), "$.id");
        api.awaitStatus(threadId, runId, "completed");

        var request = model.requests().getFirst();
        assertThat(((SystemMessage) request.messages().getFirst()).text()).isEqualTo("Ajude com pedidos.\n\nResponda em uma frase.");
        assertThat(request.toolSpecifications()).extracting(ToolSpecification::name)
                .containsExactlyInAnyOrder("get_order_status", "calculate", "convert_timezone", "date_calc", "get_current_datetime");
    }

    @Test
    void creationErrors() throws Exception {
        api.createRun(threadId, "{\"assistant_id\":\"" + assistantId + "\",\"stream\":true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Streaming is not supported."));
        api.createRun(threadId, "{\"assistant_id\":\"asst_nao_existe\"}").andExpect(status().isNotFound());
        api.createRun("thread_nao_existe", "{\"assistant_id\":\"" + assistantId + "\"}").andExpect(status().isNotFound());
        mvc.perform(get("/v1/threads/{t}/runs/{r}", threadId, "run_nao_existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.message").value("No run found with id 'run_nao_existe'."));
    }

    @Test
    void listNewestFirst() throws Exception {
        model.enqueueText("um");
        String first = api.run(threadId, assistantId);
        api.awaitStatus(threadId, first, "completed");
        model.enqueueText("dois");
        String second = api.run(threadId, assistantId);
        api.awaitStatus(threadId, second, "completed");

        mvc.perform(get("/v1/threads/{t}/runs", threadId))
                .andExpect(jsonPath("$.object").value("list"))
                .andExpect(jsonPath("$.first_id").value(second))
                .andExpect(jsonPath("$.data[0].id").value(second))
                .andExpect(jsonPath("$.data[0].thread_id").value(threadId))
                .andExpect(jsonPath("$.data[1].id").value(first));
    }

    @Test
    void threadAndRunInOneCall() throws Exception {
        model.enqueueText("Olá!");
        String body = api.body(api.postJson("/v1/threads/runs", """
                {"assistant_id":"%s","thread":{"messages":[{"role":"user","content":"oi"}],"metadata":{"k":"v"}}}"""
                .formatted(assistantId)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("queued")));
        String newThread = JsonPath.read(body, "$.thread_id");
        api.awaitStatus(newThread, JsonPath.read(body, "$.id"), "completed");

        mvc.perform(get("/v1/threads/{t}/messages", newThread).param("order", "asc"))
                .andExpect(jsonPath("$.data[0].content[0].text.value").value("oi"))
                .andExpect(jsonPath("$.data[1].content[0].text.value").value("Olá!"));
        mvc.perform(get("/v1/threads/{t}", newThread)).andExpect(jsonPath("$.metadata.k").value("v"));
    }

    @Test
    void oneActiveRunPerThreadAcrossV1AndSync() throws Exception {
        String runId = requireAction();
        int callsBefore = model.calls();

        api.createRun(threadId, "{\"assistant_id\":\"" + assistantId + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Thread " + threadId + " already has an active run " + runId + "."));
        api.postJson("/v1/threads/{t}/messages", "{\"role\":\"user\",\"content\":\"e agora?\"}", threadId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Can't add messages to " + threadId + " while a run " + runId + " is active."));
        api.postJson("/chat", "{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"oi\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
        api.postJson("/tools/result", "{\"conversation_id\":\"" + threadId + "\",\"tool_name\":\"get_order_status\",\"tool_output\":\"x\"}")
                .andExpect(status().isBadRequest());
        assertThat(model.calls()).isEqualTo(callsBefore);

        mvc.perform(post("/v1/threads/{t}/runs/{r}/cancel", threadId, runId)).andExpect(status().isOk());
        api.postJson("/v1/threads/{t}/messages", "{\"role\":\"user\",\"content\":\"e agora?\"}", threadId)
                .andExpect(status().isOk());
    }

    @Test
    void additionalMessageWithAnImageReachesTheModel() throws Exception {
        model.enqueueText("Um gato.");
        String runId = JsonPath.read(api.body(api.createRun(threadId, "{\"assistant_id\":\"" + assistantId + "\","
                + "\"additional_messages\":[{\"role\":\"user\",\"content\":[{\"type\":\"text\",\"text\":\"o que é isto?\"},"
                + "{\"type\":\"image_url\",\"image_url\":{\"url\":\"data:image/png;base64,iVBORw0KGgo=\"}}]}]}")), "$.id");
        api.awaitStatus(threadId, runId, "completed");

        assertThat(conversations.messages(threadId)).filteredOn(m -> !m.images().isEmpty()).singleElement()
                .satisfies(m -> {
                    assertThat(m.content()).isEqualTo("o que é isto?");
                    assertThat(m.images().getFirst().inMediaStore()).isTrue();
                });
        assertThat(model.requests().getFirst().messages()).filteredOn(UserMessage.class::isInstance)
                .map(UserMessage.class::cast).last()
                .satisfies(sent -> assertThat(sent.contents()).hasSize(2).last().isInstanceOf(ImageContent.class));
    }
}
