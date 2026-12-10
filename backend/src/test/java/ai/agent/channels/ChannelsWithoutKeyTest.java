package ai.agent.channels;

import ai.agent.support.FakeTelegram;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterAll;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** AGENT_SECRETS_KEY is optional: without it, the first bot token generates secrets.key in the data directory. */
@SpringBootTest(properties = "agent.channels.run-poll=20ms")
@AutoConfigureMockMvc
class ChannelsWithoutKeyTest {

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

    @AfterAll
    static void close() {
        telegram.close();
    }

    @Test
    void theFirstChannelGeneratesTheSecretsKeyAndWorks() throws Exception {
        assertThat(dataDir.resolve("secrets.key")).doesNotExist();
        String assistant = JsonPath.read(mvc.perform(post("/v1/assistants").contentType(MediaType.APPLICATION_JSON)
                .content("{\"model\":\"stub:stub-model\"}")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");

        String created = mvc.perform(post("/channels").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"bot_token\":\"" + FakeTelegram.TOKEN + "\",\"assistant_id\":\"" + assistant + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(created, "$.id");

        assertThat(dataDir.resolve("secrets.key")).exists();
        assertThat(created).doesNotContain(FakeTelegram.TOKEN);
        mvc.perform(post("/channels/{id}/activate", id).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        await().atMost(Duration.ofSeconds(5)).until(() -> JsonPath.read(mvc.perform(get("/channels/{id}", id)).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8), "$.connection.status").equals("connected"));
        mvc.perform(delete("/channels/{id}", id)).andExpect(status().isOk());
    }
}
