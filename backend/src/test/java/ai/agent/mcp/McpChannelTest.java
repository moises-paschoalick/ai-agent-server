package ai.agent.mcp;

import ai.agent.support.FakeMcp;
import ai.agent.support.FakeTelegram;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.time.Duration;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A contact of a channel asks something the service knows: the tool runs on the server and the answer goes back. */
@SpringBootTest(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.channels.run-poll=20ms"})
@AutoConfigureMockMvc
@DirtiesContext
class McpChannelTest {

    private static final FakeTelegram telegram = new FakeTelegram();
    private static final FakeMcp fake = new FakeMcp();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.telegram.api-url", telegram::url);
        registry.add("agent.data-dir", dataDir::toString);
    }

    @AfterAll
    static void close() {
        telegram.close();
        fake.close();
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;

    private String created(String path, String json) throws Exception {
        return JsonPath.read(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    @Test
    void theContactGetsWhatTheToolFound() throws Exception {
        model.reset();
        String server = created("/mcp-servers", "{\"name\":\"Shop\",\"url\":\"" + fake.url() + "\"}");
        String assistant = created("/v1/assistants", "{\"model\":\"stub:stub-model\",\"tools\":[{\"type\":\"mcp\",\"server_label\":\"shop\",\"server_id\":\""
                + server + "\",\"allowed_tools\":[\"search\"]}]}");
        String channel = created("/channels", "{\"name\":\"Loja\",\"assistant_id\":\"" + assistant + "\",\"bot_token\":\"" + FakeTelegram.TOKEN + "\"}");
        mvc.perform(post("/channels/{id}/activate", channel).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        model.enqueueToolCalls(call("call_1", "shop__search", "{\"query\":\"camiseta\"}"));
        model.enqueueText("Custa 50 reais.");

        telegram.text("7", "quanto custa a camiseta?");

        await().atMost(Duration.ofSeconds(12)).untilAsserted(() ->
                assertThat(telegram.sent.stream().map(FakeTelegram.Sent::text)).containsExactly("Custa 50 reais."));
        assertThat(fake.calls).containsExactly("search {\"query\":\"camiseta\"}");
    }
}
