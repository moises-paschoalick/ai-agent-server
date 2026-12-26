package ai.agent.security;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** No client keys and a playground key file that cannot be written (its folder is a file): no key at all. */
@SpringBootTest(properties = {"agent.api-keys=", "agent.playground-key-file=build.gradle/playground.key"})
class NoApiKeysConfiguredTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter securityFilterChain;

    @Test
    void startsAndRejectsProtectedRoutesButKeepsHealthOpen() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityFilterChain).build();

        mvc.perform(get("/tools").header(HttpHeaders.AUTHORIZATION, "Bearer test-api-key-0123456789abcdef"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("invalid_api_key"))
                .andExpect(jsonPath("$.error.message").value("No API keys are configured on the server."));
        mvc.perform(get("/health")).andExpect(status().isOk());
    }
}
