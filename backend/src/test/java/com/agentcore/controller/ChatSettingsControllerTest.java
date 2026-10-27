package com.agentcore.controller;

import com.agentcore.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ChatSettingsControllerTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;

    @BeforeEach
    void setUp() {
        model.reset();
    }

    private void chat() throws Exception {
        String threadId = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(), "$.conversation_id");
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"oi\"}")).andExpect(status().isOk());
    }

    private ResultActions putJson(String path, String json) throws Exception {
        return mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void systemPromptIsSentToTheModel() throws Exception {
        putJson("/system-prompt", "{\"system_prompt\":\"Responda como um pirata.\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.system_prompt").value("Responda como um pirata."));
        mvc.perform(get("/system-prompt")).andExpect(jsonPath("$.system_prompt").value("Responda como um pirata."));

        chat();

        assertThat(((SystemMessage) model.lastRequest().messages().getFirst()).text()).isEqualTo("Responda como um pirata.");
    }

    @Test
    void emptySystemPromptRemovesIt() throws Exception {
        putJson("/system-prompt", "{\"system_prompt\":\"\"}").andExpect(status().isOk());
        chat();
        assertThat(model.lastRequest().messages().getFirst()).isInstanceOf(UserMessage.class);
    }

    @Test
    void invalidSystemPromptIsRejected() throws Exception {
        putJson("/system-prompt", "{}").andExpect(status().isBadRequest());
        putJson("/system-prompt", "{\"system_prompt\":\"" + "x".repeat(20_001) + "\"}").andExpect(status().isBadRequest());
    }

    @Test
    void modelIsUsedByChat() throws Exception {
        mvc.perform(get("/model")).andExpect(jsonPath("$.model").value("stub:stub-model"));

        putJson("/model", "{\"model\":\"stub:outro\"}").andExpect(status().isOk()).andExpect(jsonPath("$.model").value("stub:outro"));
        chat();

        assertThat(model.lastModelName()).isEqualTo("outro");
    }

    @Test
    void inactiveProviderIsRejectedAndTheModelIsKept() throws Exception {
        putJson("/model", "{\"model\":\"offline:x\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Provider 'offline' is not configured."));
        mvc.perform(get("/model")).andExpect(jsonPath("$.model").value("stub:stub-model"));
    }
}
