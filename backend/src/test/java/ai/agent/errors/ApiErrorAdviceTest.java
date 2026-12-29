package ai.agent.errors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(ApiErrorAdviceTest.FailingController.class)
class ApiErrorAdviceTest {

    @RestController
    static class FailingController {
        @GetMapping("/test/boom")
        String boom() {
            throw new IllegalStateException("secret internal detail");
        }

        @GetMapping("/v1/test/missing")
        String missing() {
            throw new NotFoundException("No thread found with id 'thread_x'.");
        }

        @GetMapping("/v1/test/field")
        String field() {
            throw new ValidationException("model is required", "model");
        }

        @GetMapping("/v1/test/boom")
        String v1Boom() {
            throw new IllegalStateException("secret internal detail");
        }

        @GetMapping({"/test/list", "/v1/test/list"})
        String list(@RequestParam(defaultValue = "20") int limit, @RequestParam(defaultValue = "false") boolean all) {
            return limit + " " + all;
        }

        @PostMapping("/v1/test/echo")
        Map<String, Object> echo(@RequestBody Map<String, Object> body) {
            return body;
        }
    }

    @Autowired
    private MockMvc mvc;

    @Test
    void malformedJsonReturns400() throws Exception {
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON).content("{invalido"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
    }

    @Test
    void missingPromptReturns400() throws Exception {
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON).content("{\"conversation_id\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"))
                .andExpect(jsonPath("$.error.message").isNotEmpty());
    }

    @Test
    void parameterOfAnotherTypeReturns400() throws Exception {
        for (String limit : new String[]{"abc<b>", "99999999999999999999"}) {
            mvc.perform(get("/v1/test/list").param("limit", limit))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.type").value("invalid_request_error"))
                    .andExpect(jsonPath("$.error.param").value("limit"))
                    .andExpect(jsonPath("$.error.message").value("limit must be a valid number."));
        }
        mvc.perform(get("/test/list").param("all", "maybe"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"))
                .andExpect(jsonPath("$.error.message").value("all has an invalid value."));
    }

    /** The real list routes, which answered 500. */
    @Test
    void realListWithInvalidLimitReturns400() throws Exception {
        mvc.perform(get("/v1/assistants").param("limit", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("limit"));
    }

    @Test
    void unsupportedMethodReturns405() throws Exception {
        mvc.perform(put("/threads"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error.code").value("method_not_allowed"));
    }

    @Test
    void unknownRouteReturnsJson404EvenForHtmlClients() throws Exception {
        mvc.perform(get("/rota-que-nao-existe").accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error.code").value("not_found"));
    }

    @Test
    void unexpectedErrorReturns500WithoutInternals() throws Exception {
        mvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("server_error"))
                .andExpect(content().string(not(containsString("secret internal detail"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
    }

    @Test
    void v1NotFoundHasTypeParamAndCode() throws Exception {
        mvc.perform(get("/v1/test/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.message").value("No thread found with id 'thread_x'."))
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"))
                .andExpect(jsonPath("$.error.param").isEmpty())
                .andExpect(jsonPath("$.error.code").value("not_found"));
    }

    @Test
    void v1FieldErrorCarriesParam() throws Exception {
        mvc.perform(get("/v1/test/field"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"))
                .andExpect(jsonPath("$.error.param").value("model"));
    }

    @Test
    void v1UnknownRouteIsJson404InV1Format() throws Exception {
        mvc.perform(get("/v1/nao-existe").accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"))
                .andExpect(jsonPath("$.error.code").value("not_found"));
    }

    @Test
    void v1MalformedJson() throws Exception {
        mvc.perform(post("/v1/test/echo").contentType(MediaType.APPLICATION_JSON).content("{invalido"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"))
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
    }

    @Test
    void v1MethodNotAllowed() throws Exception {
        mvc.perform(get("/v1/test/echo"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"))
                .andExpect(jsonPath("$.error.code").value("method_not_allowed"));
    }

    @Test
    void v1UnexpectedErrorIsServerError() throws Exception {
        mvc.perform(get("/v1/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.type").value("server_error"))
                .andExpect(content().string(not(containsString("secret internal detail"))));
    }

    @Test
    void syncRoutesKeepTheirFormat() throws Exception {
        mvc.perform(get("/threads/thread_nao_existe/history"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("not_found"))
                .andExpect(jsonPath("$.error.type").doesNotExist())
                .andExpect(jsonPath("$.error.param").doesNotExist());
    }
}
