package ai.agent.security;

import ai.agent.memory.ConversationStore;
import ai.agent.support.StubChatModel;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "agent.api-keys=test-api-key-0123456789abcdef, chave-b-0123456789abcdefghij")
class SecurityTest {

    private static final String VALID = "Bearer test-api-key-0123456789abcdef";

    @Autowired
    private WebApplicationContext context;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter securityFilterChain;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ConversationStore conversations;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityFilterChain).build();
        model.reset();
    }

    @Test
    void validKeyIsAccepted() throws Exception {
        mvc.perform(get("/tools").header(HttpHeaders.AUTHORIZATION, VALID)).andExpect(status().isOk());
    }

    @Test
    void anyConfiguredKeyIsAccepted() throws Exception {
        mvc.perform(get("/tools").header(HttpHeaders.AUTHORIZATION, "Bearer chave-b-0123456789abcdefghij")).andExpect(status().isOk());
    }

    @Test
    void missingHeaderIsRejectedBeforeTheEndpoint() throws Exception {
        String threadId = conversations.create();

        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"oi\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("invalid_api_key"))
                .andExpect(jsonPath("$.error.message").value("Missing API key. Send Authorization: Bearer <key>."));

        assertThat(conversations.messages(threadId)).isEmpty();
        assertThat(model.calls()).isZero();
    }

    @Test
    void wrongKeyIsRejectedAndMasked() throws Exception {
        mvc.perform(get("/ai/joke").header(HttpHeaders.AUTHORIZATION, "Bearer sk-local-abcdef-xyz"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.message").value("Incorrect API key provided: sk-lo***xyz"))
                .andExpect(content().string(not(org.hamcrest.Matchers.containsString("sk-local-abcdef-xyz"))));
        assertThat(model.calls()).isZero();
    }

    @Test
    void shortWrongKeyIsFullyMasked() throws Exception {
        mvc.perform(get("/tools").header(HttpHeaders.AUTHORIZATION, "Bearer abc123"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.message").value("Incorrect API key provided: ***"));
    }

    @Test
    void otherSchemesAreRejected() throws Exception {
        mvc.perform(get("/tools").header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/tools").header(HttpHeaders.AUTHORIZATION, "test-api-key-0123456789abcdef"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void healthIsOpen() throws Exception {
        mvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    /** Meta has no key: 403 is the webhook's own answer to a wrong verify token. */
    @Test
    void onlyTheWhatsAppWebhookIsOpenUnderPublic() throws Exception {
        mvc.perform(get("/public/whatsapp/chn_none/webhook")).andExpect(status().isForbidden());
        mvc.perform(get("/public/outra-coisa")).andExpect(status().isUnauthorized());
        mvc.perform(get("/channels")).andExpect(status().isUnauthorized());
    }

    @Test
    void preflightIsNotRejected() throws Exception {
        mvc.perform(options("/chat")).andExpect(status().is(not(401)));
    }

    @Test
    void syncFormatHasNoType() throws Exception {
        mvc.perform(get("/threads"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error.code").value("invalid_api_key"))
                .andExpect(jsonPath("$.error.type").doesNotExist());
    }

    @Test
    void v1FormatHasTypeAndParam() throws Exception {
        mvc.perform(get("/v1/assistants"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"))
                .andExpect(jsonPath("$.error.param").isEmpty())
                .andExpect(jsonPath("$.error.code").value("invalid_api_key"));
    }

    @Test
    void postWithoutCsrfWorksAndCreatesNoSession() throws Exception {
        mvc.perform(post("/threads").header(HttpHeaders.AUTHORIZATION, VALID))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }
}
