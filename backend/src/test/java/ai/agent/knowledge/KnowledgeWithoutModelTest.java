package ai.agent.knowledge;

import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Only a provider without embeddings is active, and AGENT_EMBEDDING_MODEL is empty. */
@SpringBootTest(properties = {"agent.store.type=postgres", "agent.embedding.model=", "agent.llm.providers.anthropic.api-key=test-key",
        "agent.llm.providers.anthropic.discover=false"})
@AutoConfigureMockMvc
@DirtiesContext
@Testcontainers(disabledWithoutDocker = true)
class KnowledgeWithoutModelTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("agent.store.database-url", PostgresTestDatabase::url);
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void theErrorNamesTheVariable() throws Exception {
        PostgresTestDatabase.fresh(); // no base of another class with the same name
        mvc.perform(post("/knowledge-bases").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Catálogo\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.param").value("embedding_model"))
                .andExpect(jsonPath("$.error.message").value(containsString("AGENT_EMBEDDING_MODEL")));
    }
}
