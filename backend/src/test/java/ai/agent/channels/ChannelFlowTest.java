package ai.agent.channels;

import ai.agent.runs.Run;
import ai.agent.runs.RunStore;

import ai.agent.flows.FlowService;
import ai.agent.flows.FlowViews;
import ai.agent.support.FakeTelegram;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;

import static ai.agent.support.FakeTelegram.TOKEN;
import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A Telegram contact gets the answer of a run that used a flow, with nobody filling the tool result. */
@SpringBootTest(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.channels.run-poll=20ms"})
@AutoConfigureMockMvc
class ChannelFlowTest {

    private static final FakeTelegram telegram = new FakeTelegram();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.telegram.api-url", telegram::url);
        registry.add("agent.data-dir", dataDir::toString);
    }

    /** Deleting stops the bot, so no poller of this cached context keeps running into the next test classes. */
    @AfterEach
    void removeChannels() throws Exception {
        for (Channel channel : store.channels()) {
            mvc.perform(delete("/channels/{id}", channel.id())).andExpect(status().isOk());
        }
    }

    @AfterAll
    static void close() {
        telegram.close();
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private FlowService flows;
    @Autowired
    private ChannelStore store;
    @Autowired
    private RunStore runs;

    private String postJson(String path, String json, Object... vars) throws Exception {
        return mvc.perform(post(path, vars).contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void contactGetsTheAnswerOfAFlow() throws Exception {
        FlowViews.Request request = JsonMapper.builder().build().readValue("""
                {"trigger":{"name":"consultar_pedido","description":"Order status","parameters":{"type":"object",
                  "properties":{"id":{"type":"string"}},"required":["id"]}},
                 "nodes":[{"id":"s","type":"set","config":{"operations":[{"op":"set","path":"msg.payload.status","value":"enviado"}]}},
                          {"id":"out","type":"tool-output","config":{}}],
                 "edges":[{"source":"trigger","target":"s"},{"source":"s","target":"out"}]}""", FlowViews.Request.class);
        flows.publish(flows.create(request).id());
        String assistant = JsonPath.read(postJson("/v1/assistants", """
                {"model":"stub:stub-model","tools":[{"type":"function","function":{"name":"consultar_pedido","description":"copy",
                 "parameters":{"type":"object","properties":{}}}}]}"""), "$.id");
        String channel = JsonPath.read(postJson("/channels", "{\"name\":\"Pedidos\",\"bot_token\":\"" + TOKEN + "\",\"assistant_id\":\"" + assistant + "\"}"), "$.id");
        postJson("/channels/{id}/activate", "{}", channel);
        await().atMost(Duration.ofSeconds(5)).until(() -> JsonPath.read(mvc.perform(get("/channels/{id}", channel)).andReturn().getResponse()
                .getContentAsString(), "$.connection.status").equals("connected"));

        model.reset();
        model.enqueueToolCalls(call("call_1", "consultar_pedido", "{\"id\":\"A1\"}"));
        model.enqueueText("Seu pedido foi enviado.");
        telegram.text("7", "cadê meu pedido A1?");

        await().atMost(Duration.ofSeconds(8)).untilAsserted(() -> assertThat(telegram.sent).extracting(FakeTelegram.Sent::text)
                .contains("Seu pedido foi enviado."));

        // A channel's run: origin channel, without a key, answering the contact's message
        Run run = runs.all().stream().filter(r -> r.metadata().containsKey(ChannelProcessor.RUN_MESSAGE)).findFirst().orElseThrow();
        assertThat(run.origin()).isEqualTo(Run.ORIGIN_CHANNEL);
        assertThat(run.entry()).isEqualTo(Run.ENTRY_V1);
        assertThat(run.caller()).isNull();
        assertThat(run.userMessageId()).isNotNull();
    }
}
