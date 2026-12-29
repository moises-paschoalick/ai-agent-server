package ai.agent.security;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /playground/api-key shows the playground key only to a request that carries it (the front's proxy). */
@SpringBootTest(properties = {
        "agent.api-keys=" + PlaygroundApiKeyTest.CLIENT_KEY})
class PlaygroundApiKeyTest {

    static final String CLIENT_KEY = "client-key-0123456789abcdefgh";
    static final String PLAYGROUND_KEY = "playground-key-0123456789abcdef";

    @DynamicPropertySource
    static void playgroundKey(DynamicPropertyRegistry registry) {
        registry.add("agent.playground-key-file", () -> PlaygroundKeyFiles.write(PLAYGROUND_KEY));
    }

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
    void thePlaygroundReadsItsKey() throws Exception {
        mvc.perform(get("/playground/api-key").header(HttpHeaders.AUTHORIZATION, "Bearer " + PLAYGROUND_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value(PLAYGROUND_KEY))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")));
    }

    @Test
    void aClientKeyDoesNotReadIt() throws Exception {
        mvc.perform(get("/playground/api-key").header(HttpHeaders.AUTHORIZATION, "Bearer " + CLIENT_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.key").doesNotExist());
    }

    @Test
    void withoutAKeyItIs401() throws Exception {
        mvc.perform(get("/playground/api-key")).andExpect(status().isUnauthorized());
    }
}
