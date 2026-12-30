package ai.agent.channels;

import ai.agent.support.FakeTelegram;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static ai.agent.support.FakeTelegram.TOKEN;
import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** A client tool that no program answers does not leave the contact, nor the next messages, waiting. */
@SpringBootTest(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.channels.run-poll=20ms",
        "agent.channels.first-backoff=50ms", "agent.channels.client-tool-wait=1s"})
@AutoConfigureMockMvc
class ChannelClientToolTest {

    private static final FakeTelegram telegram = new FakeTelegram();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.telegram.api-url", telegram::url);
        registry.add("agent.data-dir", dataDir::toString);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;

    private String channel;

    @BeforeEach
    void connect() throws Exception {
        telegram.reset();
        model.reset();
        String assistant = JsonPath.read(send("/v1/assistants", "{\"model\":\"stub:stub-model\",\"tools\":[{\"type\":\"function\","
                + "\"function\":{\"name\":\"get_order_status\",\"parameters\":{\"type\":\"object\",\"properties\":{}}}}]}"), "$.id");
        channel = JsonPath.read(send("/channels", "{\"name\":\"Atendimento\",\"bot_token\":\"" + TOKEN + "\",\"assistant_id\":\""
                + assistant + "\",\"failure_text\":\"falha\",\"refusal_text\":\"recusa\"}"), "$.id");
        send("/channels/" + channel + "/activate", "{}");
        await().until(() -> JsonPath.read(read("/channels/" + channel), "$.connection.status").equals("connected"));
    }

    @AfterEach
    void remove() throws Exception {
        mvc.perform(delete("/channels/{id}", channel));
    }

    @AfterAll
    static void close() {
        telegram.close();
    }

    private String send(String path, String json) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String read(String path) throws Exception {
        return mvc.perform(get(path)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private List<String> sent() {
        return telegram.sent.stream().map(FakeTelegram.Sent::text).toList();
    }

    @Test
    void theModelGoesOnWithoutTheToolAndTheNextMessageIsAnswered() {
        model.enqueueToolCalls(call("call_1", "get_order_status", "{}"));
        model.enqueueText("Não consegui consultar o pedido.");
        model.enqueueText("Sim, abrimos amanhã.");
        telegram.text("7", "meu pedido?");
        telegram.text("7", "abrem amanhã?");
        await().atMost(Duration.ofSeconds(8)).untilAsserted(() ->
                assertThat(sent()).containsExactly("Não consegui consultar o pedido.", "Sim, abrimos amanhã."));
        assertThat(model.requests().get(1).messages().toString()).contains(ChannelProcessor.TOOL_UNAVAILABLE);
    }

    @Test
    void waitsOnlyOnceInARun() {
        for (int i = 0; i < 4; i++) {
            model.enqueueToolCalls(call("call_a" + i, "get_order_status", "{}"), call("call_b" + i, "get_order_status", "{}"));
        }
        model.enqueueText("Não consegui.");
        long start = System.nanoTime();
        telegram.text("7", "meu pedido?");
        await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> assertThat(sent()).containsExactly("Não consegui."));
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isBetween(Duration.ofMillis(900), Duration.ofMillis(3500));
    }

    @Test
    void aResultInTimeIsUsed() throws Exception {
        model.enqueueToolCalls(call("call_1", "get_order_status", "{}"));
        model.enqueueText("Foi enviado.");
        telegram.text("7", "meu pedido?");
        String messages = "/channels/" + channel + "/messages";
        await().pollInterval(Duration.ofMillis(20)).until(() -> read(messages).contains("requires_action"));
        String json = read(messages);
        send("/v1/threads/" + JsonPath.read(json, "$.data[0].thread_id") + "/runs/" + JsonPath.read(json, "$.data[0].run.id") + "/submit_tool_outputs",
                "{\"tool_outputs\":[{\"tool_call_id\":\"call_1\",\"output\":\"shipped\"}]}");
        await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> assertThat(sent()).containsExactly("Foi enviado."));
        assertThat(model.lastRequest().messages().toString()).contains("shipped").doesNotContain(ChannelProcessor.TOOL_UNAVAILABLE);
    }
}
