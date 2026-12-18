package ai.agent.security;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Without client keys nor AGENT_API_KEY, the generated playground key is the only one accepted. */
@SpringBootTest(properties = "agent.api-keys=")
class PlaygroundKeyOnlyTest {

    private static final Path KEY_FILE = Path.of("build/test-data/playground-only/" + System.nanoTime() + "/playground.key");

    @DynamicPropertySource
    static void keyFile(DynamicPropertyRegistry registry) {
        registry.add("agent.playground-key-file", KEY_FILE::toString);
    }

    @Autowired
    private WebApplicationContext context;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter securityFilterChain;

    @Test
    void acceptsOnlyTheGeneratedPlaygroundKey() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityFilterChain).build();
        String key = Files.readString(KEY_FILE);

        mvc.perform(get("/tools").header(HttpHeaders.AUTHORIZATION, "Bearer " + key)).andExpect(status().isOk());
        mvc.perform(get("/tools").header(HttpHeaders.AUTHORIZATION, "Bearer test-api-key-0123456789abcdef"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("invalid_api_key"));
        mvc.perform(get("/health")).andExpect(status().isOk());
    }
}
