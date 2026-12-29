package ai.agent.knowledge;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** With AGENT_STORE=memory; {@link KnowledgeStatusPostgresTest} has the other case. */
@SpringBootTest
@AutoConfigureMockMvc
class KnowledgeStatusTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void statusSaysWhatIsMissing() throws Exception {
        mvc.perform(get("/knowledge-bases/status")).andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.reason").value(containsString("PostgreSQL")));
    }

    @Test
    void theOtherRoutesAnswer400() throws Exception {
        mvc.perform(post("/knowledge-bases").contentType("application/json").content("{\"name\":\"Catálogo\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("knowledge_unavailable"))
                .andExpect(jsonPath("$.error.message").value(containsString("PostgreSQL")));
        for (String route : new String[]{"/v1/files", "/v1/vector_stores", "/v1/vector_stores/vs_1/files"}) {
            mvc.perform(get(route)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("knowledge_unavailable"))
                    .andExpect(jsonPath("$.error.type").value("invalid_request_error"));
        }
    }
}
