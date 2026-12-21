package ai.agent.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The "offline" stub provider is declared without a key: saving one from the playground turns it on at once. */
@SpringBootTest(properties = "agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
class ProviderKeysControllerTest {

    static final String KEY = "offline-key-0123456789abcdefWXYZ";

    @DynamicPropertySource
    static void dataDir(DynamicPropertyRegistry registry) {
        registry.add("agent.data-dir", () -> "build/test-data/provider-keys/" + System.nanoTime());
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void savesAKeyThatWorksAtOnceAndIsNeverShownWhole() throws Exception {
        String model = "{\"model\":\"offline:stub-model\"}";
        mvc.perform(put("/model").contentType(MediaType.APPLICATION_JSON).content(model))
                .andExpect(status().isBadRequest());

        mvc.perform(put("/providers/offline/key").contentType(MediaType.APPLICATION_JSON).content("{\"api_key\":\"" + KEY + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("stored"))
                .andExpect(jsonPath("$.masked_key").value("offline…WXYZ"))
                .andExpect(content().string(not(containsString(KEY))));

        mvc.perform(get("/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id=='offline')].source").value("stored"))
                .andExpect(jsonPath("$.data[?(@.id=='stub')].source").value("env"))
                .andExpect(content().string(not(containsString(KEY))));

        mvc.perform(put("/model").contentType(MediaType.APPLICATION_JSON).content(model))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("offline:stub-model"));
        mvc.perform(put("/model").contentType(MediaType.APPLICATION_JSON).content("{\"model\":\"\"}"))
                .andExpect(status().isOk());

        mvc.perform(delete("/providers/offline/key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("none"));
    }

    @Test
    void anEnvironmentKeyCannotBeChanged() throws Exception {
        mvc.perform(put("/providers/stub/key").contentType(MediaType.APPLICATION_JSON).content("{\"api_key\":\"" + KEY + "\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void refusesABadKey() throws Exception {
        mvc.perform(put("/providers/offline/key").contentType(MediaType.APPLICATION_JSON).content("{\"api_key\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").doesNotExist());
        mvc.perform(put("/providers/nope/key").contentType(MediaType.APPLICATION_JSON).content("{\"api_key\":\"" + KEY + "\"}"))
                .andExpect(status().isNotFound());
    }
}
