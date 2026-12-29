package ai.agent.api.v1;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Assistants on the memory store: file_search is accepted, linking a base is not. */
@SpringBootTest
@AutoConfigureMockMvc
class KnowledgeUnavailableTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void basesCannotBeLinked() throws Exception {
        String body = "{\"model\":\"stub:stub-model\",\"tools\":[{\"type\":\"file_search\"}],\"tool_resources\":{\"file_search\":{\"vector_store_ids\":%s}}}";
        mvc.perform(post("/v1/assistants").contentType(MediaType.APPLICATION_JSON).content(body.formatted("[\"vs_a\"]")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("knowledge_unavailable"));
        mvc.perform(post("/v1/assistants").contentType(MediaType.APPLICATION_JSON).content(body.formatted("[]")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tools", hasSize(1))).andExpect(jsonPath("$.tool_resources").isEmpty());
    }
}
