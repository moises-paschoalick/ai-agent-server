package com.agentcore.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "agent.llm.aliases.fast.model=stub:fast-model",
        "agent.llm.providers.stub.models=stub-model,outro",
        "agent.llm.providers.offline.models=never-listed"})
@AutoConfigureMockMvc
class ModelsControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void defaultThenAliasesThenActiveProviderModels() throws Exception {
        mvc.perform(get("/models"))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"stub:stub-model\",\"fast\",\"stub:outro\"]", org.springframework.test.json.JsonCompareMode.STRICT));
    }

    @Test
    void requiresTheApiKey() throws Exception {
        mvc.perform(get("/models").header(HttpHeaders.AUTHORIZATION, "Bearer wrong-key"))
                .andExpect(status().isUnauthorized());
    }
}
