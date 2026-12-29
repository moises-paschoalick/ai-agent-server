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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "agent.api-keys=test-api-key-0123456789abcdef",
        "agent.cors.allowed-origins=https://site.example, http://localhost:*"})
class CorsTest {

    private static final String VALID = "Bearer test-api-key-0123456789abcdef";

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
    void preflightFromAnAllowedOriginNeedsNoKey() throws Exception {
        mvc.perform(options("/chat")
                        .header(HttpHeaders.ORIGIN, "https://site.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization, content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://site.example"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void originPatternsMatchAnyPort() throws Exception {
        mvc.perform(options("/v1/assistants")
                        .header(HttpHeaders.ORIGIN, "http://localhost:8765")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:8765"));
    }

    @Test
    void callFromAnAllowedOriginStillNeedsTheKey() throws Exception {
        mvc.perform(get("/tools").header(HttpHeaders.ORIGIN, "https://site.example"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/tools").header(HttpHeaders.ORIGIN, "https://site.example").header(HttpHeaders.AUTHORIZATION, VALID))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://site.example"));
    }

    @Test
    void otherOriginsAreRefused() throws Exception {
        mvc.perform(options("/chat")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void noOriginsMeansNoCorsConfiguration() {
        assertThat(SecurityConfig.corsSource(List.of()).getCorsConfigurations()).containsOnlyKeys("/public/channels/**");
        assertThat(SecurityConfig.corsSource(List.of("", " ")).getCorsConfigurations()).containsOnlyKeys("/public/channels/**");
    }

    @Test
    void onlyTheWebChatIsOpenToAnySite() throws Exception {
        mvc.perform(options("/public/channels/chn_1/messages")
                        .header(HttpHeaders.ORIGIN, "https://any.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type, x-visitor-token"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"));
        mvc.perform(get("/public/web-chat.js")).andExpect(status().isOk());
        mvc.perform(get("/public/other")).andExpect(status().isUnauthorized());
    }
}
