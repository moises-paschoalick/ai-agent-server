package com.agentcore.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ToolControllerTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void dataDir(DynamicPropertyRegistry registry) {
        registry.add("agent.data-dir", () -> dataDir.resolve(String.valueOf(System.nanoTime())).toString());
    }

    @Autowired
    private MockMvc mvc;

    private ResultActions create(String json) throws Exception {
        return mvc.perform(post("/tools").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions replace(String name, String json) throws Exception {
        return mvc.perform(put("/tools/{name}", name).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void listsSeedAndSystemToolsWithKind() throws Exception {
        mvc.perform(get("/tools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='get_weather')].kind").value("dynamic"))
                .andExpect(jsonPath("$[?(@.name=='get_order_status')].kind").value("dynamic"))
                .andExpect(jsonPath("$[?(@.name=='list_orders')].kind").value("dynamic"))
                .andExpect(jsonPath("$[?(@.name=='get_current_datetime')].kind").value("system"))
                .andExpect(jsonPath("$[?(@.name=='calculate')].kind").value("system"))
                .andExpect(jsonPath("$[?(@.name=='date_calc')].kind").value("system"))
                .andExpect(jsonPath("$[?(@.name=='convert_timezone')].kind").value("system"));
    }

    @Test
    void getUnknownToolReturns404() throws Exception {
        mvc.perform(get("/tools/nao_existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("not_found"));
    }

    @Test
    void createKeepsTheSchemaIdentical() throws Exception {
        create(ToolDefinitionJsonTest.COMPLEX)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("dynamic"));

        String body = mvc.perform(get("/tools/search")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        ObjectMapper mapper = new ObjectMapper();
        assertThat(mapper.readTree(body).get("parameters"))
                .isEqualTo(mapper.readTree(ToolDefinitionJsonTest.COMPLEX).get("parameters"));
    }

    @Test
    void createWithoutParametersUsesAnEmptyObject() throws Exception {
        create("{\"name\":\"ping\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parameters.type").value("object"))
                .andExpect(jsonPath("$.parameters.properties").isEmpty())
                .andExpect(jsonPath("$.strict").value(false));
    }

    @Test
    void duplicateAndSystemNamesConflict() throws Exception {
        create("{\"name\":\"get_weather\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("conflict"));
        create("{\"name\":\"get_current_datetime\"}").andExpect(status().isConflict());
        create("{\"name\":\"calculate\"}").andExpect(status().isConflict());
    }

    @Test
    void invalidNameIsRejected() throws Exception {
        create("{\"name\":\"get weather!\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"));
    }

    @Test
    void invalidSchemaIsRejectedWithItsPath() throws Exception {
        create("{\"name\":\"x\",\"parameters\":{\"type\":\"object\",\"properties\":{\"when\":{\"type\":\"date\"}}}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("properties.when")));
        create("{\"name\":\"y\",\"parameters\":{\"type\":\"object\",\"properties\":{},\"required\":[\"city\"]}}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownKeywordsArePreserved() throws Exception {
        create("{\"name\":\"when\",\"parameters\":{\"type\":\"object\",\"properties\":{\"at\":{\"type\":\"string\",\"format\":\"date-time\"}}}}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parameters.properties.at.format").value("date-time"));
    }

    @Test
    void updateReplacesTheDefinition() throws Exception {
        replace("get_weather", "{\"description\":\"novo\",\"parameters\":{\"type\":\"object\",\"properties\":{\"q\":{\"type\":\"string\"}}}}")
                .andExpect(status().isOk());
        mvc.perform(get("/tools/get_weather"))
                .andExpect(jsonPath("$.description").value("novo"))
                .andExpect(jsonPath("$.parameters.properties.q.type").value("string"));
    }

    @Test
    void updateRules() throws Exception {
        replace("get_weather", "{\"name\":\"get_clima\"}").andExpect(status().isBadRequest());
        replace("get_current_datetime", "{}").andExpect(status().isConflict());
        replace("nao_existe", "{}").andExpect(status().isNotFound());
    }

    @Test
    void deleteRemovesDynamicToolsOnly() throws Exception {
        mvc.perform(delete("/tools/list_orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Tool deleted"));
        mvc.perform(get("/tools/list_orders")).andExpect(status().isNotFound());
        mvc.perform(get("/tools")).andExpect(jsonPath("$[*].name", not(hasItem("list_orders"))));

        mvc.perform(delete("/tools/get_current_datetime")).andExpect(status().isConflict());
        mvc.perform(delete("/tools/nao_existe")).andExpect(status().isNotFound());
    }
}
