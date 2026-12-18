package ai.agent.support;

import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.test.web.servlet.setup.ConfigurableMockMvcBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Every auto-configured MockMvc sends the test API key, so tests focus on behavior.
 * Security tests build their own MockMvc without it.
 */
@Component
public class DefaultApiKeyMockMvc implements MockMvcBuilderCustomizer {

    public static final String TEST_API_KEY = "test-api-key-0123456789abcdef";

    @Override
    public void customize(ConfigurableMockMvcBuilder<?> builder) {
        builder.defaultRequest(get("/").header(HttpHeaders.AUTHORIZATION, "Bearer " + TEST_API_KEY));
    }
}
