package ai.agent.api.v1;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AssistantsControllerTest {

    @Autowired
    private MockMvc mvc;

    private ResultActions create(String json) throws Exception {
        return mvc.perform(post("/v1/assistants").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String createId(String json) throws Exception {
        return JsonPath.read(create(json).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    @Test
    void minimalAssistantHasTheFullObject() throws Exception {
        create("{\"model\":\"stub:stub-model\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(org.hamcrest.Matchers.matchesPattern("^asst_[A-Za-z0-9]{24}$")))
                .andExpect(jsonPath("$.object").value("assistant"))
                .andExpect(jsonPath("$.created_at").isNumber())
                .andExpect(jsonPath("$.name").isEmpty())
                .andExpect(jsonPath("$.description").isEmpty())
                .andExpect(jsonPath("$.instructions").isEmpty())
                .andExpect(jsonPath("$.tools").isEmpty())
                .andExpect(jsonPath("$.tool_resources").isMap())
                .andExpect(jsonPath("$.tool_resources").isEmpty())
                .andExpect(jsonPath("$.metadata").isEmpty())
                .andExpect(jsonPath("$.temperature").isEmpty())
                .andExpect(jsonPath("$.top_p").isEmpty())
                .andExpect(jsonPath("$.response_format").isEmpty())
                .andExpect(jsonPath("$.model").value("stub:stub-model"));
    }

    @Test
    void exportGetsANewIdAndKeepsKnownFields() throws Exception {
        create("""
                {"id":"asst_original","object":"assistant","created_at":1700000000,"name":"Pedidos",
                 "model":"stub:stub-model","instructions":"Ajude.","temperature":0.2,"top_p":0.9,
                 "metadata":{"team":"x"},"tool_resources":{"code_interpreter":{"file_ids":[]}},
                 "tools":[{"type":"retrieval"},{"type":"function","function":{"name":"get_order_status",
                   "parameters":{"type":"object","properties":{"order_id":{"type":"string"}},"required":["order_id"]}}}],
                 "response_format":"auto"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(org.hamcrest.Matchers.not("asst_original")))
                .andExpect(jsonPath("$.created_at").value(org.hamcrest.Matchers.greaterThan(1700000000)))
                .andExpect(jsonPath("$.name").value("Pedidos"))
                .andExpect(jsonPath("$.top_p").value(0.9))
                .andExpect(jsonPath("$.metadata.team").value("x"))
                .andExpect(jsonPath("$.tool_resources").isMap())
                .andExpect(jsonPath("$.tool_resources").isEmpty())
                .andExpect(jsonPath("$.tools.length()").value(1))
                .andExpect(jsonPath("$.tools[0].type").value("function"))
                .andExpect(jsonPath("$.tools[0].function.parameters.required[0]").value("order_id"))
                .andExpect(jsonPath("$.response_format").value("auto"));
    }

    @Test
    void validationErrorsUseTheV1FormatWithParam() throws Exception {
        create("{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"))
                .andExpect(jsonPath("$.error.param").value("model"));
        create("{\"model\":\"stub:m\",\"tools\":[{\"type\":\"code_interpreter\"}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Tool type 'code_interpreter' is not supported."));
        create("{\"model\":\"stub:m\",\"temperature\":3}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("temperature"));
    }

    @Test
    void getUpdateListAndDelete() throws Exception {
        String id = createId("{\"model\":\"stub:stub-model\",\"name\":\"A\"}");

        mvc.perform(post("/v1/assistants/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"instructions\":\"Seja breve.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instructions").value("Seja breve."))
                .andExpect(jsonPath("$.name").value("A"))
                .andExpect(jsonPath("$.id").value(id));

        mvc.perform(get("/v1/assistants").param("limit", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.object").value("list"))
                .andExpect(jsonPath("$.first_id").isNotEmpty())
                .andExpect(jsonPath("$.has_more").value(false))
                .andExpect(jsonPath("$.data[?(@.id=='" + id + "')].object").value("assistant"));

        mvc.perform(delete("/v1/assistants/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.object").value("assistant.deleted"))
                .andExpect(jsonPath("$.deleted").value(true));

        mvc.perform(get("/v1/assistants/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.message").value("No assistant found with id '" + id + "'."))
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"));
    }

    @Test
    void unknownAssistantIs404() throws Exception {
        mvc.perform(get("/v1/assistants/asst_nao_existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.message").value("No assistant found with id 'asst_nao_existe'."));
    }

    @Test
    void parallelToolCallsIsOnByDefaultAndCanBeTurnedOff() throws Exception {
        String id = createId("{\"model\":\"stub:stub-model\",\"name\":\"p\"}");
        mvc.perform(get("/v1/assistants/{id}", id)).andExpect(jsonPath("$.parallel_tool_calls").value(true));

        mvc.perform(post("/v1/assistants/{id}", id).contentType(MediaType.APPLICATION_JSON).content("{\"parallel_tool_calls\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.parallel_tool_calls").value(false)).andExpect(jsonPath("$.name").value("p"));
        // A partial update without the field keeps it
        mvc.perform(post("/v1/assistants/{id}", id).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"q\"}"))
                .andExpect(jsonPath("$.parallel_tool_calls").value(false));
        mvc.perform(get("/v1/assistants/{id}", id)).andExpect(jsonPath("$.parallel_tool_calls").value(false));

        create("{\"model\":\"stub:stub-model\",\"parallel_tool_calls\":\"sim\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("parallel_tool_calls"));
    }
}
