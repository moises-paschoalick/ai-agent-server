package ai.agent.api.v1;

import ai.agent.support.FakeTelegram;
import ai.agent.support.FakeWhatsApp;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A contact asks about the documents: the search runs on the server and the answer goes back by the channel. */
@TestPropertySource(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.channels.run-poll=20ms"})
class KnowledgeChannelsTest extends KnowledgeApi {

    private static final FakeTelegram telegram = new FakeTelegram();
    private static final FakeWhatsApp meta = new FakeWhatsApp();

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void channels(DynamicPropertyRegistry registry) {
        registry.add("agent.telegram.api-url", telegram::url);
        registry.add("agent.whatsapp.api-url", meta::url);
        registry.add("agent.data-dir", dataDir::toString);
    }

    @AfterAll
    static void close() {
        telegram.close();
        meta.close();
    }

    private String channel(String fields) throws Exception {
        String base = base("Catálogo");
        indexed(base, "catalogo.txt", "Camiseta azul custa 50 reais");
        String id = read(post("/channels", "{\"name\":\"Loja\",\"assistant_id\":\"" + assistant("Loja", base) + "\"," + fields + "}")
                .andExpect(status().isOk()), "$.id");
        post("/channels/" + id + "/activate", "{}").andExpect(status().isOk());
        model.enqueueToolCalls(call("call_1", "search_knowledge", "{\"query\":\"camiseta azul\"}"));
        model.enqueueText("Custa 50 reais.");
        return id;
    }

    private void answered(String channel, Callable<List<String>> answers) throws Exception {
        await().atMost(Duration.ofSeconds(12)).untilAsserted(() -> assertThat(answers.call()).containsExactly("Custa 50 reais."));
        assertThat(model.lastRequest().messages().toString()).contains("catalogo.txt").contains("Camiseta azul custa 50 reais");
        delete("/channels/" + channel).andExpect(status().isOk());
    }

    @Test
    void telegram() throws Exception {
        String channel = channel("\"bot_token\":\"" + FakeTelegram.TOKEN + "\"");
        telegram.text("7", "quanto custa a camiseta azul?");
        answered(channel, () -> telegram.sent.stream().map(FakeTelegram.Sent::text).toList());
    }

    @Test
    void whatsApp() throws Exception {
        String channel = channel("\"type\":\"whatsapp\",\"phone_number_id\":\"" + FakeWhatsApp.PHONE_ID + "\",\"access_token\":\"" + FakeWhatsApp.TOKEN
                + "\",\"app_secret\":\"" + FakeWhatsApp.APP_SECRET + "\"");
        String body = FakeWhatsApp.notification(FakeWhatsApp.PHONE_ID, "wamid.1", "5511987654321", FakeWhatsApp.text("quanto custa a camiseta azul?"));
        mvc.perform(MockMvcRequestBuilders.post("/public/whatsapp/{id}/webhook", channel).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Hub-Signature-256", FakeWhatsApp.signature(body))).andExpect(status().isOk());
        answered(channel, () -> meta.texts);
    }
}
