package ai.agent.flows;

import ai.agent.assistants.Assistant;
import ai.agent.assistants.AssistantService;
import ai.agent.assistants.AssistantTool;
import ai.agent.assistants.AssistantToolPolicy;
import ai.agent.engine.FlowToolSelection;
import ai.agent.engine.FlowTools;
import ai.agent.tools.ToolService;
import dev.langchain4j.agent.tool.ToolSpecification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** AGENT_FLOWS_ENABLED=false: no routes, and a published flow is neither offered nor run; its declaration is a client tool. */
@SpringBootTest(properties = "agent.flows.enabled=false")
@AutoConfigureMockMvc
class FlowsDisabledTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.data-dir", dataDir::toString);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private FlowService flows;
    @Autowired
    private FlowTools flowTools;
    @Autowired
    private AssistantToolPolicy policy;
    @Autowired
    private ToolService tools;
    @Autowired
    private AssistantService assistants;

    @Test
    void routesAnswer404() throws Exception {
        mvc.perform(get("/flows")).andExpect(status().isNotFound());
        mvc.perform(post("/flows")).andExpect(status().isNotFound());
        mvc.perform(get("/flow-connections")).andExpect(status().isNotFound());
        mvc.perform(get("/flow-connections/fconn_1/schemas")).andExpect(status().isNotFound());
        mvc.perform(post("/flow-connections/fconn_1/query")).andExpect(status().isNotFound());
    }

    @Test
    void aFlowPublishedBeforeIsNotOfferedNorRun() {
        FlowViews.Request request = JsonMapper.builder().build().readValue("""
                {"trigger":{"name":"consultar_off","description":"d","parameters":{"type":"object"}},
                 "nodes":[{"id":"out","type":"tool-output","config":{}}],"edges":[{"source":"trigger","target":"out"}]}""", FlowViews.Request.class);
        flows.publish(flows.create(request).id());

        assertThat(flowTools.isFlow("consultar_off")).isFalse();
        assertThat(flowTools.definitions(FlowToolSelection.only(Set.of("consultar_off")))).isEmpty();
        assertThat(tools.list()).noneMatch(t -> t.name().equals("consultar_off"));
        assertThat(policy.resolve(List.of(AssistantTool.function("consultar_off", "d", Map.of("type", "object"), null))).clientTools())
                .extracting(ToolSpecification::name).containsExactly("consultar_off");

        // The assistant keeps the function as sent: with flows off it is not a declaration of the flow
        Assistant assistant = assistants.create(JsonMapper.builder().build().readTree("""
                {"model":"stub:stub-model","tools":[{"type":"function","function":{"name":"consultar_off","description":"sent",
                 "parameters":{"type":"object","properties":{}}}}]}"""));
        assertThat(assistant.tools().getFirst().function().description()).isEqualTo("sent");
    }
}
