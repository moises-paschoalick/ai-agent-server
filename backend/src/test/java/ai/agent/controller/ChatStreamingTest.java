package ai.agent.controller;

import ai.agent.dto.ChatPromptRequest;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.support.StubChatModel;
import ai.agent.support.StubStreamingChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.output.TokenUsage;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
class ChatStreamingTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ai.agent.llm.ModelDiscovery discovery;
    @Autowired
    private StubStreamingChatModel streaming;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private ai.agent.runs.RunStore runs;
    @Autowired
    private ChatController controller;

    private String threadId;

    record Event(String name, String data) {
        <T> T json(String path) {
            return JsonPath.read(data, path);
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        discovery.models(); // the price comes only from the discovery cache
        threadId = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(), "$.conversation_id");
    }

    private MvcResult send(String path, String json) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json)).andReturn();
    }

    private MvcResult chat(String prompt, boolean stream) throws Exception {
        return send("/chat", "{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"" + prompt + "\""
                + (stream ? ",\"stream\":true" : "") + "}");
    }

    static List<Event> events(String body) {
        List<Event> events = new ArrayList<>();
        for (String block : body.split("\n\n")) {
            if (block.isBlank()) {
                continue;
            }
            String name = null;
            String data = null;
            for (String line : block.split("\n")) {
                if (line.startsWith("event: ")) {
                    name = line.substring(7);
                } else if (line.startsWith("data: ")) {
                    data = line.substring(6);
                }
            }
            events.add(new Event(name, data));
        }
        return events;
    }

    private static List<Event> events(MvcResult result) throws Exception {
        return events(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void textArrivesInPiecesThenTheMessage() throws Exception {
        model.enqueueText("Olá mundo", new TokenUsage(3, 4));

        MvcResult result = chat("oi", true);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getResponse().getContentType()).startsWith("text/event-stream");
        assertThat(result.getResponse().getHeader("X-Accel-Buffering")).isEqualTo("no");
        assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-cache");
        List<Event> events = events(result);
        assertThat(events).extracting(Event::name).containsExactly("delta", "delta", "message");
        assertThat(events.subList(0, 2)).extracting(e -> e.<String>json("$.content")).containsExactly("Olá ", "mundo");
        Event message = events.getLast();
        assertThat(message.<String>json("$.type")).isEqualTo("message");
        assertThat(message.<String>json("$.content")).isEqualTo("Olá mundo");
        assertThat(message.<Integer>json("$.metadata.total_tokens")).isEqualTo(7);
        assertThat(message.<Integer>json("$.metadata.prompt_tokens")).isEqualTo(3);
        assertThat(message.<Integer>json("$.metadata.completion_tokens")).isEqualTo(4);
        assertThat(message.<Double>json("$.metadata.cost_usd")).isEqualTo(0.0000019); // 3 × 0.1 + 4 × 0.4 per 1M
        assertThat(message.<Integer>json("$.metadata.ttft_ms")).isNotNull();
        assertThat(conversations.messages(threadId)).extracting(StoredMessage::content).containsExactly("oi", "Olá mundo");
    }

    @Test
    void aSystemToolInTheMiddleKeepsStreamingAndEndsAsWithoutStreaming() throws Exception {
        model.enqueueToolCalls(call("call_1", "calculate", "{\"expression\":\"2+2\"}"));
        model.enqueueText("Dá 4.");
        String plain = JsonPath.read(chat("quanto é 2+2?", false).getResponse().getContentAsString(), "$.content");

        model.enqueueToolCalls(call("call_2", "calculate", "{\"expression\":\"2+2\"}"));
        model.enqueueText("Dá 4.");
        List<Event> events = events(chat("quanto é 2+2?", true));

        assertThat(events).extracting(Event::name).containsExactly("delta", "delta", "message");
        assertThat(events.getLast().<String>json("$.content")).isEqualTo(plain);
    }

    @Test
    void aClientToolEndsTheStreamAndItsResultCanStreamToo() throws Exception {
        model.enqueueToolCalls(call("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}"));

        List<Event> events = events(chat("status do A-1001?", true));

        assertThat(events).extracting(Event::name).containsExactly("tool_call");
        assertThat(events.getFirst().data()).isEqualTo(
                "{\"type\":\"tool_call\",\"tool\":\"get_order_status\",\"tool_input\":{\"order_id\":\"A-1001\"},\"tool_call_id\":\"call_1\"}");

        model.enqueueText("Foi enviado.");
        List<Event> resumed = events(send("/tools/result", "{\"conversation_id\":\"" + threadId
                + "\",\"tool_name\":\"get_order_status\",\"tool_output\":\"shipped\",\"stream\":true}"));
        assertThat(resumed).extracting(Event::name).containsExactly("delta", "delta", "message");
        assertThat(resumed.getLast().<String>json("$.content")).isEqualTo("Foi enviado.");
    }

    @Test
    void aFailureAfterTheFirstPieceIsAnErrorEvent() throws Exception {
        model.enqueueText("um dois três");
        streaming.failAfterPieces(1, new TimeoutException("too slow"));

        List<Event> events = events(chat("oi", true));

        assertThat(events).extracting(Event::name).containsExactly("delta", "error");
        assertThat(events.getLast().<String>json("$.code")).isEqualTo("timeout");
        assertThat(conversations.messages(threadId)).extracting(StoredMessage::content).containsExactly("oi");
    }

    @Test
    void errorsBeforeTheFirstEventAreTheUsualJson() throws Exception {
        MvcResult unknown = send("/chat", "{\"conversation_id\":\"thread_nope\",\"prompt\":\"oi\",\"stream\":true}");
        assertThat(unknown.getResponse().getStatus()).isEqualTo(404);
        assertThat(unknown.getResponse().getContentType()).startsWith("application/json");

        assertThat(send("/chat", "{\"conversation_id\":\"" + threadId + "\",\"stream\":true}").getResponse().getStatus()).isEqualTo(400);

        model.enqueueFailure(new RateLimitException("slow down"));
        MvcResult limited = chat("oi", true);
        assertThat(limited.getResponse().getStatus()).isEqualTo(429);
        assertThat(JsonPath.<String>read(limited.getResponse().getContentAsString(), "$.error.code")).isEqualTo("rate_limit_exceeded");
    }

    @Test
    void aThreadWithAnActiveRunAnswersAsWithoutStreaming() throws Exception {
        String assistant = JsonPath.read(send("/v1/assistants", "{\"model\":\"stub:stub-model\",\"tools\":[{\"type\":\"function\","
                + "\"function\":{\"name\":\"get_order_status\",\"parameters\":{\"type\":\"object\",\"properties\":{}}}}]}")
                .getResponse().getContentAsString(), "$.id");
        threadId = JsonPath.read(send("/v1/threads", "{\"messages\":[{\"role\":\"user\",\"content\":\"status?\"}]}")
                .getResponse().getContentAsString(), "$.id");
        model.enqueueToolCalls(call("call_9", "get_order_status", "{}"));
        String run = JsonPath.read(send("/v1/threads/" + threadId + "/runs", "{\"assistant_id\":\"" + assistant + "\"}")
                .getResponse().getContentAsString(), "$.id");
        org.awaitility.Awaitility.await().until(() -> JsonPath.<String>read(mvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/threads/{t}/runs/{r}", threadId, run))
                .andReturn().getResponse().getContentAsString(), "$.status").equals("requires_action"));

        MvcResult plain = chat("oi", false);
        MvcResult streamed = chat("oi", true);

        assertThat(streamed.getResponse().getStatus()).isEqualTo(plain.getResponse().getStatus()).isGreaterThanOrEqualTo(400);
        assertThat(streamed.getResponse().getContentAsString()).isEqualTo(plain.getResponse().getContentAsString());
    }

    @Test
    void timeToFirstPieceIsShorterThanTheWholeAnswer() throws Exception {
        model.enqueueText("um dois três quatro");
        streaming.delayBetweenPieces(50);

        Event message = events(chat("oi", true)).getLast();

        int ttft = message.json("$.metadata.ttft_ms");
        int latency = message.json("$.metadata.latency_ms");
        assertThat(ttft).isGreaterThanOrEqualTo(40).isLessThan(latency);
    }

    @Test
    void aClientThatLeavesStopsTheGenerationAndFreesTheThread() throws Exception {
        model.enqueueText("um dois três quatro cinco");
        streaming.delayBetweenPieces(20);
        LeavingResponse response = new LeavingResponse(1);

        controller.chat(new ChatPromptRequest(threadId, "oi", null, true, null, null, null, null), response);

        org.awaitility.Awaitility.await().until(() -> streaming.cancelled() == 1);
        // What the model had written is kept, marked as stopped
        assertThat(conversations.messages(threadId)).extracting(StoredMessage::content).containsExactly("oi", "um dois ");
        assertThat(conversations.messages(threadId).getLast().interrupted()).isTrue();
        model.enqueueText("de novo");
        assertThat(JsonPath.<String>read(chat("oi de novo", false).getResponse().getContentAsString(), "$.content")).isEqualTo("de novo");
        // The run of the message whose client left is cancelled; the next one completes
        assertThat(runs.forThread(threadId)).extracting(r -> r.status().json()).containsExactly("cancelled", "completed");
    }

    /** A response whose client disconnects after {@code writes} events. */
    static final class LeavingResponse extends MockHttpServletResponse {

        private final int writes;
        private int written;

        LeavingResponse(int writes) {
            this.writes = writes;
        }

        @Override
        public ServletOutputStream getOutputStream() {
            ServletOutputStream real = super.getOutputStream();
            return new ServletOutputStream() {
                @Override
                public void write(int b) throws IOException {
                    real.write(b);
                }

                @Override
                public void flush() throws IOException {
                    if (++written > writes) {
                        throw new IOException("Broken pipe");
                    }
                    real.flush();
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setWriteListener(WriteListener listener) {
                }
            };
        }
    }

    @Test
    void streamingKeepsTheImagesOfTheMessage() throws Exception {
        model.enqueueText("Um gato.");

        MvcResult result = send("/chat", "{\"conversation_id\":\"" + threadId
                + "\",\"prompt\":\"o que é isto?\",\"images\":[\"data:image/png;base64,iVBORw0KGgo=\"],\"stream\":true}");

        assertThat(events(result)).last().extracting(Event::name).isEqualTo("message");
        assertThat(conversations.messages(threadId).getFirst().images()).hasSize(1);
    }
}
