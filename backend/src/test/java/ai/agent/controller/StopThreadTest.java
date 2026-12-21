package ai.agent.controller;

import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.support.StubChatModel;
import ai.agent.support.StubStreamingChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.FinishReason;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Stopping an answer: POST /threads/{id}/stop for the playground, the cancel route for a run, and answers cut by the limit. */
@SpringBootTest
@AutoConfigureMockMvc
class StopThreadTest {

    /** Long enough to last 20 seconds when nobody stops it. */
    private static final String LONG = "bla ".repeat(1000);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private StubStreamingChatModel streaming;
    @Autowired
    private ConversationStore conversations;

    private String threadId;

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        threadId = JsonPath.read(body(mvc.perform(post("/threads")).andReturn()), "$.conversation_id");
    }

    private static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private MvcResult send(String path, String json) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json)).andReturn();
    }

    private String read(String path) throws Exception {
        return body(mvc.perform(get(path)).andReturn());
    }

    private CompletableFuture<MvcResult> chat(String prompt, boolean stream) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return send("/chat", "{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"" + prompt + "\",\"stream\":" + stream + "}");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private void enqueueLong() {
        model.enqueueText(LONG);
        streaming.delayBetweenPieces(20);
    }

    private String stop() throws Exception {
        MvcResult result = send("/threads/" + threadId + "/stop", "");
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return body(result);
    }

    private List<String> statuses() throws Exception {
        return JsonPath.read(read("/v1/threads/" + threadId + "/runs?order=asc"), "$.data[*].status");
    }

    @Test
    void stoppingWithoutStreamingAnswersWithWhatThereWas() throws Exception {
        enqueueLong();
        CompletableFuture<MvcResult> chat = chat("escreva", false);
        await().pollDelay(300, TimeUnit.MILLISECONDS).until(() -> streaming.streams() == 1);

        String stopped = stop();
        String reply = body(chat.get(2, TimeUnit.SECONDS));

        assertThat(JsonPath.<Boolean>read(stopped, "$.stopped")).isTrue();
        assertThat(chat.get().getResponse().getStatus()).isEqualTo(200);
        assertThat(JsonPath.<String>read(reply, "$.type")).isEqualTo("message");
        assertThat(JsonPath.<String>read(reply, "$.incomplete_reason")).isEqualTo("run_cancelled");
        assertThat(JsonPath.<String>read(reply, "$.content")).startsWith("bla bla ").hasSizeLessThan(LONG.length());
        assertThat(statuses()).containsExactly("cancelled");
        String history = read("/threads/" + threadId + "/history");
        assertThat(JsonPath.<List<String>>read(history, "$[*].incomplete_reason")).containsExactly(null, "run_cancelled");
        assertThat(JsonPath.<String>read(history, "$[1].content")).isEqualTo(JsonPath.<String>read(reply, "$.content"));

        streaming.delayBetweenPieces(0);
        model.enqueueText("de novo");
        String next = body(chat("oi de novo", false).get(2, TimeUnit.SECONDS));
        assertThat(JsonPath.<String>read(next, "$.content")).isEqualTo("de novo");
        assertThat(JsonPath.<Object>read(next, "$.incomplete_reason")).isNull();
        assertThat(model.lastRequest().messages().toString()).doesNotContain("bla");
    }

    @Test
    void stoppingAStreamEndsItWithTheMessage() throws Exception {
        enqueueLong();
        CompletableFuture<MvcResult> chat = chat("escreva", true);
        await().pollDelay(300, TimeUnit.MILLISECONDS).until(() -> streaming.streams() == 1);

        stop();
        List<ChatStreamingTest.Event> events = ChatStreamingTest.events(body(chat.get(2, TimeUnit.SECONDS)));

        ChatStreamingTest.Event last = events.getLast();
        assertThat(last.name()).isEqualTo("message");
        assertThat(events.subList(0, events.size() - 1)).isNotEmpty().allMatch(e -> e.name().equals("delta"));
        assertThat(last.<String>json("$.incomplete_reason")).isEqualTo("run_cancelled");
        assertThat(last.<String>json("$.content")).isEqualTo("bla ".repeat(events.size() - 1));
    }

    @Test
    void stoppingBeforeTheFirstPieceLeavesNoMessage() throws Exception {
        CountDownLatch never = new CountDownLatch(1);
        model.enqueueBlockingText(never, "tarde");
        CompletableFuture<MvcResult> chat = chat("escreva", false);
        await().until(() -> model.calls() == 1);

        stop();
        String reply = body(chat.get(2, TimeUnit.SECONDS));
        never.countDown();

        assertThat(JsonPath.<String>read(reply, "$.content")).isEmpty();
        assertThat(JsonPath.<String>read(reply, "$.incomplete_reason")).isEqualTo("run_cancelled");
        assertThat(conversations.messages(threadId)).extracting(StoredMessage::content).containsExactly("escreva");
    }

    @Test
    void stoppingAnAnswerThatEndedChangesNothing() throws Exception {
        model.enqueueText("pronto");
        chat("oi", false).get(2, TimeUnit.SECONDS);

        String stopped = stop();

        assertThat(JsonPath.<Boolean>read(stopped, "$.stopped")).isFalse();
        assertThat(JsonPath.<Object>read(stopped, "$.run_id")).isNull();
        assertThat(statuses()).containsExactly("completed");
    }

    @Test
    void stoppingWhileWaitingForAClientToolEndsTheRun() throws Exception {
        model.enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        chat("status?", false).get(2, TimeUnit.SECONDS);

        assertThat(JsonPath.<Boolean>read(stop(), "$.stopped")).isTrue();

        assertThat(statuses()).containsExactly("cancelled");
        assertThat(conversations.pendingToolCalls(threadId)).isEmpty();
        assertThat(conversations.messages(threadId).getLast().content()).isEqualTo("Tool call cancelled.");
    }

    @Test
    void anUnknownThreadIs404() throws Exception {
        assertThat(send("/threads/thread_nope/stop", "").getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void theCancelRouteStopsAPlaygroundRunWithoutWaitingForIt() throws Exception {
        enqueueLong();
        CompletableFuture<MvcResult> chat = chat("escreva", false);
        await().pollDelay(300, TimeUnit.MILLISECONDS).until(() -> streaming.streams() == 1);
        String run = JsonPath.read(read("/v1/threads/" + threadId + "/runs"), "$.data[0].id");

        MvcResult cancelled = CompletableFuture.supplyAsync(() -> {
            try {
                return send("/v1/threads/" + threadId + "/runs/" + run + "/cancel", "");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).get(2, TimeUnit.SECONDS);

        assertThat(cancelled.getResponse().getStatus()).isEqualTo(200);
        assertThat(JsonPath.<String>read(body(cancelled), "$.status")).isEqualTo("cancelling");
        chat.get(2, TimeUnit.SECONDS);
        assertThat(statuses()).containsExactly("cancelled");
        assertThat(send("/v1/threads/" + threadId + "/runs/" + run + "/cancel", "").getResponse().getStatus()).isEqualTo(400);
    }

    private String v1Run() throws Exception {
        String assistant = JsonPath.read(body(send("/v1/assistants", "{\"model\":\"stub:stub-model\"}")), "$.id");
        threadId = JsonPath.read(body(send("/v1/threads", "{\"messages\":[{\"role\":\"user\",\"content\":\"escreva\"}]}")), "$.id");
        return JsonPath.read(body(send("/v1/threads/" + threadId + "/runs", "{\"assistant_id\":\"" + assistant + "\"}")), "$.id");
    }

    private String run(String id) throws Exception {
        return read("/v1/threads/" + threadId + "/runs/" + id);
    }

    @Test
    void cancellingAV1RunStopsTheModelAndKeepsTheTextAsIncomplete() throws Exception {
        enqueueLong();
        String run = v1Run();
        await().pollDelay(300, TimeUnit.MILLISECONDS).until(() -> streaming.streams() == 1);

        // Stop is for the playground: another kind of run goes on
        assertThat(JsonPath.<Boolean>read(stop(), "$.stopped")).isFalse();
        assertThat(JsonPath.<String>read(body(send("/v1/threads/" + threadId + "/runs/" + run + "/cancel", "")), "$.status")).isEqualTo("cancelling");

        await().atMost(2, TimeUnit.SECONDS).until(() -> JsonPath.<String>read(run(run), "$.status").equals("cancelled"));
        await().until(() -> streaming.cancelled() == 1);
        String message = read("/v1/threads/" + threadId + "/messages");
        assertThat(JsonPath.<String>read(message, "$.data[0].status")).isEqualTo("incomplete");
        assertThat(JsonPath.<String>read(message, "$.data[0].incomplete_details.reason")).isEqualTo("run_cancelled");
        assertThat(JsonPath.<Object>read(message, "$.data[0].completed_at")).isNull();
        assertThat(JsonPath.<Integer>read(message, "$.data[0].incomplete_at")).isEqualTo(JsonPath.<Integer>read(message, "$.data[0].created_at"));
        assertThat(JsonPath.<String>read(message, "$.data[0].run_id")).isEqualTo(run);
        assertThat(JsonPath.<String>read(message, "$.data[1].status")).isEqualTo("completed");
    }

    private void enqueueCut() {
        model.enqueue(ChatResponse.builder().aiMessage(AiMessage.from("Um texto que")).modelName("stub-model")
                .finishReason(FinishReason.LENGTH).build());
    }

    @Test
    void aV1RunCutByTheLimitIsIncomplete() throws Exception {
        enqueueCut();
        String run = v1Run();

        await().until(() -> JsonPath.<String>read(run(run), "$.status").equals("incomplete"));
        assertThat(JsonPath.<String>read(run(run), "$.incomplete_details.reason")).isEqualTo("max_completion_tokens");
        String message = read("/v1/threads/" + threadId + "/messages");
        assertThat(JsonPath.<String>read(message, "$.data[0].status")).isEqualTo("incomplete");
        assertThat(JsonPath.<String>read(message, "$.data[0].incomplete_details.reason")).isEqualTo("max_tokens");
        assertThat(JsonPath.<String>read(message, "$.data[0].run_id")).isEqualTo(run);
    }

    @Test
    void aChatAnswerCutByTheLimitSaysSo() throws Exception {
        enqueueCut();
        String reply = body(chat("escreva", false).get(2, TimeUnit.SECONDS));

        assertThat(JsonPath.<String>read(reply, "$.content")).isEqualTo("Um texto que");
        assertThat(JsonPath.<String>read(reply, "$.incomplete_reason")).isEqualTo("max_completion_tokens");
        assertThat(JsonPath.<String>read(read("/threads/" + threadId + "/history"), "$[1].incomplete_reason")).isEqualTo("max_completion_tokens");
        assertThat(statuses()).containsExactly("incomplete");
    }
}
