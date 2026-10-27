package com.agentcore.controller;

import com.agentcore.services.JokeDictionary;
import com.agentcore.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.exception.AuthenticationException;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PromptControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StubChatModel model;

    @Autowired
    private JokeDictionary dictionary;

    @BeforeEach
    void resetModel() {
        model.reset();
    }

    private ResultActions postJoke(String body) throws Exception {
        return mvc.perform(post("/ai/joke").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String sentPrompt() {
        return ((UserMessage) model.lastRequest().messages().getLast()).singleText();
    }

    @Test
    void getDrawsBothTermsAndReportsModelAndLatency() throws Exception {
        model.answer("uma piada");
        String body = mvc.perform(get("/ai/joke"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.joke").value("uma piada"))
                .andExpect(jsonPath("$.provider").value("stub"))
                .andExpect(jsonPath("$.model").value(StubChatModel.MODEL_NAME))
                .andExpect(jsonPath("$.latency_ms").value(greaterThanOrEqualTo(0)))
                .andReturn().getResponse().getContentAsString();

        String adjective = JsonPath.read(body, "$.adjective");
        String content = JsonPath.read(body, "$.content");
        assertThat(dictionary.adjectives()).contains(adjective);
        assertThat(dictionary.contents()).contains(content);
        assertThat(sentPrompt()).contains(adjective, content);
    }

    @Test
    void modelParameterSelectsProviderAndModel() throws Exception {
        mvc.perform(get("/ai/joke").param("model", "stub:outro-modelo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("stub"));
        assertThat(model.lastModelName()).isEqualTo("outro-modelo");
    }

    @Test
    void modelParameterWorksOnPost() throws Exception {
        mvc.perform(post("/ai/joke").param("model", "stub:via-post")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        assertThat(model.lastModelName()).isEqualTo("via-post");
    }

    @Test
    void inactiveProviderReturns400WithoutCallingAnyModel() throws Exception {
        mvc.perform(get("/ai/joke").param("model", "offline:x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"))
                .andExpect(jsonPath("$.error.message").value("Provider 'offline' is not configured."));
        assertThat(model.calls()).isZero();
    }

    @Test
    void modelLongerThan200CharsIsRejected() throws Exception {
        mvc.perform(get("/ai/joke").param("model", "m".repeat(201)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
        assertThat(model.calls()).isZero();
    }

    @Test
    void postUsesGivenTerms() throws Exception {
        postJoke("{\"adjective\":\"filosófica\",\"content\":\"segunda-feira\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adjective").value("filosófica"))
                .andExpect(jsonPath("$.content").value("segunda-feira"));
        assertThat(sentPrompt()).contains("filosófica", "segunda-feira", "português do Brasil");
    }

    @Test
    void postDrawsBlankTerm() throws Exception {
        String body = postJoke("{\"adjective\":\"dramática\",\"content\":\"\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adjective").value("dramática"))
                .andReturn().getResponse().getContentAsString();
        assertThat(dictionary.contents()).contains((String) JsonPath.read(body, "$.content"));
    }

    @Test
    void postWithEmptyBodyDrawsBothTerms() throws Exception {
        String body = postJoke("{}").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(dictionary.adjectives()).contains((String) JsonPath.read(body, "$.adjective"));
        assertThat(dictionary.contents()).contains((String) JsonPath.read(body, "$.content"));
    }

    @Test
    void postWithoutBodyDrawsBothTerms() throws Exception {
        mvc.perform(post("/ai/joke")).andExpect(status().isOk());
    }

    @Test
    void termLongerThan100CharsIsRejectedWithoutCallingTheModel() throws Exception {
        postJoke("{\"content\":\"" + "x".repeat(101) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
        assertThat(model.calls()).isZero();
    }

    @Test
    void termWith100CharsIsAccepted() throws Exception {
        postJoke("{\"content\":\"" + "x".repeat(100) + "\"}").andExpect(status().isOk());
    }

    @Test
    void rateLimitReturns429() throws Exception {
        model.fail(new RateLimitException("slow down"));
        mvc.perform(get("/ai/joke"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("rate_limit_exceeded"));
    }

    @Test
    void timeoutReturns504() throws Exception {
        model.fail(new TimeoutException("too slow"));
        mvc.perform(get("/ai/joke"))
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.error.code").value("timeout"));
    }

    @Test
    void otherFailureReturns502WithoutLeakingDetails() throws Exception {
        model.fail(new AuthenticationException("Incorrect API key provided: sk-secret-123"));
        mvc.perform(get("/ai/joke"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("server_error"))
                .andExpect(content().string(not(containsString("sk-secret-123"))));
    }
}
