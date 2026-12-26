package ai.agent.security;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A front in another service: generation off, its key in AGENT_API_KEYS and marked by AGENT_PLAYGROUND_KEY. */
@SpringBootTest(properties = {
        "agent.api-keys=" + PlaygroundMarkedKeyTest.CLIENT_KEY + "," + PlaygroundMarkedKeyTest.FRONT_KEY,
        "agent.playground-key.generate=false",
        "agent.playground-key-file=" + PlaygroundMarkedKeyTest.FILE,
        "AGENT_PLAYGROUND_KEY=" + PlaygroundMarkedKeyTest.FRONT_KEY})
class PlaygroundMarkedKeyTest {

    static final String CLIENT_KEY = "client-key-marked-0123456789ab";
    static final String FRONT_KEY = "front-key-marked-0123456789abc";
    static final String FILE = "build/test-data/marked/playground.key";

    @Autowired
    private WebApplicationContext context;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter securityFilterChain;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityFilterChain).build();
    }

    @Test
    void theMarkedKeyIsThePlaygroundsAndNoFileIsCreated() throws Exception {
        mvc.perform(get("/playground/api-key").header(HttpHeaders.AUTHORIZATION, "Bearer " + FRONT_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value(FRONT_KEY));
        mvc.perform(get("/playground/api-key").header(HttpHeaders.AUTHORIZATION, "Bearer " + CLIENT_KEY))
                .andExpect(status().isNotFound());
        mvc.perform(get("/tools").header(HttpHeaders.AUTHORIZATION, "Bearer " + CLIENT_KEY)).andExpect(status().isOk());
        assertThat(Path.of(FILE)).doesNotExist();
    }
}
