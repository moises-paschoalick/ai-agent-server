package ai.agent.api.v1;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The flow decides its tool: saving, publishing, renaming and deleting a flow keep the assistants' copy equal. */
@SpringBootTest
@AutoConfigureMockMvc
class FlowToolSyncTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.data-dir", dataDir::toString);
    }

    @Autowired
    private MockMvc mvc;

    private RunsApi api;

    @BeforeEach
    void setUp() {
        api = new RunsApi(mvc);
    }

    private static String flow(String tool, String description) {
        return """
                {"trigger":{"name":"%s","description":"%s","parameters":{"type":"object","properties":{"id":{"type":"string"}},"required":["id"]}},
                 "nodes":[{"id":"out","type":"tool-output","config":{}}],"edges":[{"source":"trigger","target":"out"}]}""".formatted(tool, description);
    }

    private List<String> tools(String assistant) throws Exception {
        String body = api.body(mvc.perform(get("/v1/assistants/{a}", assistant)).andExpect(status().isOk()));
        List<String> names = JsonPath.read(body, "$.tools[*].function.name");
        List<String> descriptions = JsonPath.read(body, "$.tools[*].function.description");
        return java.util.stream.IntStream.range(0, names.size()).mapToObj(i -> names.get(i) + ":" + descriptions.get(i)).toList();
    }

    private void save(String flowId, String json) throws Exception {
        mvc.perform(put("/flows/{f}", flowId).contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isOk());
    }

    @Test
    void theAssistantFollowsTheFlowThroughItsLife() throws Exception {
        String assistant = JsonPath.read(api.body(api.postJson("/v1/assistants", """
                {"model":"stub:stub-model","tools":[{"type":"function","function":{"name":"get_current_datetime"}},
                 {"type":"function","function":{"name":"pedido_sync"}}]}""").andExpect(status().isOk())), "$.id");
        String flowId = JsonPath.read(api.body(api.postJson("/flows", flow("pedido_sync", "draft one")).andExpect(status().isOk())), "$.id");
        // Created: the declaration gets the draft's definition
        assertThat(tools(assistant)).containsExactly("get_current_datetime:null", "pedido_sync:draft one");

        // Never published: renaming the draft renames the declaration
        save(flowId, flow("pedido_sync2", "draft two"));
        assertThat(tools(assistant)).containsExactly("get_current_datetime:null", "pedido_sync2:draft two");

        api.postJson("/flows/" + flowId + "/publish", "{}").andExpect(status().isOk());
        // Published: a draft change does not touch the assistant until the next publication
        save(flowId, flow("pedido_sync2", "version two"));
        assertThat(tools(assistant)).containsExactly("get_current_datetime:null", "pedido_sync2:draft two");
        api.postJson("/flows/" + flowId + "/publish", "{}").andExpect(status().isOk());
        assertThat(tools(assistant)).containsExactly("get_current_datetime:null", "pedido_sync2:version two");

        // Renamed and published: same place, no duplicate
        save(flowId, flow("pedido_sync3", "version three"));
        api.postJson("/flows/" + flowId + "/publish", "{}").andExpect(status().isOk());
        assertThat(tools(assistant)).containsExactly("get_current_datetime:null", "pedido_sync3:version three");

        // Another flow cannot take the name, as a new flow nor by renaming
        api.postJson("/flows", flow("pedido_sync3", "an impostor")).andExpect(status().isConflict());
        String other = JsonPath.read(api.body(api.postJson("/flows", flow("pedido_outro", "other")).andExpect(status().isOk())), "$.id");
        mvc.perform(put("/flows/{f}", other).contentType(MediaType.APPLICATION_JSON).content(flow("pedido_sync3", "renamed")))
                .andExpect(status().isConflict());
        // Nor the name the flow had before being renamed and published
        mvc.perform(put("/flows/{f}", other).contentType(MediaType.APPLICATION_JSON).content(flow("pedido_sync2", "renamed")))
                .andExpect(status().isOk());
        assertThat(tools(assistant)).containsExactly("get_current_datetime:null", "pedido_sync3:version three");

        // Deleted: the declaration leaves the assistant
        mvc.perform(delete("/flows/{f}", flowId)).andExpect(status().isOk());
        assertThat(tools(assistant)).containsExactly("get_current_datetime:null");
    }
}
