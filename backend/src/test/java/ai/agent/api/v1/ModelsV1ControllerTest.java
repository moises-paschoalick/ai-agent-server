package ai.agent.api.v1;

import ai.agent.llm.ModelCatalog;
import ai.agent.llm.ModelEntry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /v1/models over the stub provider, whose fixed list stands in for a provider's /models. */
@SpringBootTest(properties = {
        "agent.llm.aliases.fast.model=stub:fast-model",
        "agent.llm.aliases.top.model=stub:stub-model",
        "agent.llm.providers.stub.models=declared-one",
        "agent.llm.providers.offline.models=never-listed"})
@AutoConfigureMockMvc
class ModelsV1ControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void favoritesThenDiscoveredChatModelsOpenAiStyle() throws Exception {
        mvc.perform(get("/v1/models"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"object":"list","data":[
                          {"id":"stub:stub-model","object":"model","created":1700000000,"owned_by":"stub",
                           "display_name":"Stub Model","context_window":1000,"favorite":true,
                           "input_modalities":["text","image"],"output_modalities":null,"supports_tools":null,
                           "pricing":{"input":0.1,"output":0.4},"scores":{"intelligence":65,"popularity":3},"supports_sampling":true},
                          {"id":"fast","object":"model","created":0,"owned_by":"alias",
                           "display_name":"stub:fast-model","context_window":null,"favorite":true,"input_modalities":null,
                           "output_modalities":null,"supports_tools":null,"pricing":null,"scores":null,"supports_sampling":true},
                          {"id":"top","object":"model","created":0,"owned_by":"alias",
                           "display_name":"stub:stub-model","context_window":1000,"favorite":true,
                           "input_modalities":["text","image"],"output_modalities":null,"supports_tools":null,
                           "pricing":{"input":0.1,"output":0.4},"scores":{"intelligence":65,"popularity":3},"supports_sampling":true},
                          {"id":"stub:declared-one","object":"model","created":0,"owned_by":"stub",
                           "display_name":null,"context_window":null,"favorite":true,"input_modalities":null,
                           "output_modalities":null,"supports_tools":null,"pricing":null,"scores":null,"supports_sampling":true},
                          {"id":"stub:discovered-chat","object":"model","created":0,"owned_by":"stub",
                           "display_name":null,"context_window":null,"favorite":false,"input_modalities":null,
                           "output_modalities":["text","image"],
                           "supports_tools":false,"pricing":null,"scores":null,"supports_sampling":true}
                        ],
                        "scores_info":{"sources":[
                          {"name":"Artificial Analysis","url":"https://artificialanalysis.ai/"},
                          {"name":"OpenRouter","url":"https://openrouter.ai/models"}]}}""", JsonCompareMode.STRICT));
    }

    @Test
    void requiresTheApiKey() throws Exception {
        mvc.perform(get("/v1/models").header(HttpHeaders.AUTHORIZATION, "Bearer wrong-key"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void noScoresInfoWithoutScores() {
        ModelCatalog catalog = mock(ModelCatalog.class);
        when(catalog.entries()).thenReturn(List.of(new ModelEntry("stub:a", "stub", null, null, 0, true)));

        assertThat(new ModelsV1Controller(catalog).list().scoresInfo()).isNull();
    }

    @Test
    void curatedAudioModelsRecommendedFirst() throws Exception {
        mvc.perform(get("/models/audio"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transcription[0].id").value("openai:gpt-4o-mini-transcribe"))
                .andExpect(jsonPath("$.transcription[0].recommended").value(true))
                .andExpect(jsonPath("$.speech[0].id").value("openai:gpt-4o-mini-tts"))
                .andExpect(jsonPath("$.speech[0].note").isString());
    }

    @Test
    void getModelsStaysAsItWas() throws Exception {
        mvc.perform(get("/models"))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"stub:stub-model\",\"fast\",\"top\",\"stub:declared-one\"]", JsonCompareMode.STRICT));
    }
}
