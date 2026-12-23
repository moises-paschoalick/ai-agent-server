package ai.agent.controller;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.info.BuildProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "agent.api-keys=test-api-key-0123456789abcdef")
class VersionControllerTest {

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
    void theVersionAndBuildTimeComeFromTheBuild() throws Exception {
        mvc.perform(get("/version").header(HttpHeaders.AUTHORIZATION, VALID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(org.hamcrest.Matchers.matchesPattern("\\d+\\.\\d+\\.\\d+.*")))
                .andExpect(jsonPath("$.built_at").value(org.hamcrest.Matchers.matchesPattern("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z")));
    }

    @Test
    void theVersionNeedsTheKey() throws Exception {
        mvc.perform(get("/version"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("version"))));
    }

    @Test
    void healthStillSaysOnlyUp() throws Exception {
        mvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}", org.springframework.test.json.JsonCompareMode.STRICT));
    }

    @Test
    void withoutBuildInfoTheVersionIsDev() {
        @SuppressWarnings("unchecked")
        ObjectProvider<BuildProperties> none = mock(ObjectProvider.class);
        assertThat(new VersionController(none).version()).isEqualTo(new VersionController.Version("dev", null));

        Properties entries = new Properties();
        entries.setProperty("version", "0.2.0");
        entries.setProperty("time", "2026-12-22T18:40:00Z");
        @SuppressWarnings("unchecked")
        ObjectProvider<BuildProperties> some = mock(ObjectProvider.class);
        when(some.getIfAvailable()).thenReturn(new BuildProperties(entries));
        assertThat(new VersionController(some).version())
                .isEqualTo(new VersionController.Version("0.2.0", Instant.parse("2026-12-22T18:40:00Z")));
    }
}
