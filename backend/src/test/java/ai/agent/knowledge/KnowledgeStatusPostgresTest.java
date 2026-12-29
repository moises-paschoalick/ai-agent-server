package ai.agent.knowledge;

import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"agent.store.type=postgres", "agent.llm.providers.openai.api-key=test-key", "agent.embedding.model="})
@AutoConfigureMockMvc
@DirtiesContext
@Testcontainers(disabledWithoutDocker = true)
class KnowledgeStatusPostgresTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("agent.store.database-url", PostgresTestDatabase::url);
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void availableWithTheDefaultModel() throws Exception {
        mvc.perform(get("/knowledge-bases/status")).andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.reason").value(nullValue()))
                .andExpect(jsonPath("$.default_embedding_model").value("openai:text-embedding-3-small"))
                .andExpect(jsonPath("$.embedding_models[0].id").value("openai:text-embedding-3-small"));
    }
}
