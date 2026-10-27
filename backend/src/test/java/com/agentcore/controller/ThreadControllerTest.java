package com.agentcore.controller;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ThreadControllerTest {

    @Autowired
    private MockMvc mvc;

    private String createThread() throws Exception {
        String body = mvc.perform(post("/threads"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.conversation_id");
    }

    @Test
    void createReturnsContractId() throws Exception {
        assertThat(createThread()).matches("^thread_[A-Za-z0-9]{24}$");
    }

    @Test
    void createdIdsAreDistinct() throws Exception {
        assertThat(createThread()).isNotEqualTo(createThread());
    }

    @Test
    void createdThreadAppearsInList() throws Exception {
        String id = createThread();
        mvc.perform(get("/threads"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasItem(id)));
    }

    @Test
    void newThreadHasEmptyHistory() throws Exception {
        mvc.perform(get("/threads/{id}/history", createThread()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void unknownHistoryReturns404() throws Exception {
        mvc.perform(get("/threads/thread_inexistente/history"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("not_found"))
                .andExpect(jsonPath("$.error.message").isNotEmpty());
    }

    @Test
    void chatOnUnknownConversationReturns404WithoutCreatingIt() throws Exception {
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversation_id\":\"thread_fantasma\",\"prompt\":\"oi\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("not_found"));

        mvc.perform(get("/threads"))
                .andExpect(jsonPath("$", not(hasItem("thread_fantasma"))));
    }

    @Test
    void deleteExistingThread() throws Exception {
        String id = createThread();
        mvc.perform(delete("/threads/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Thread deleted"));
        mvc.perform(get("/threads/{id}/history", id))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteUnknownThreadReturns404() throws Exception {
        mvc.perform(delete("/threads/thread_inexistente"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("not_found"));
    }
}
