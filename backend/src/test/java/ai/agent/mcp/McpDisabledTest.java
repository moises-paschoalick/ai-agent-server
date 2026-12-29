package ai.agent.mcp;

import ai.agent.assistants.McpItem;
import ai.agent.assistants.Assistant;
import ai.agent.assistants.AssistantRepository;
import ai.agent.engine.McpSelection;
import ai.agent.engine.McpTools;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** AGENT_MCP_ENABLED=false: no routes and no tool offered, and the assistants keep what they had. */
@SpringBootTest(properties = "agent.mcp.enabled=false")
@AutoConfigureMockMvc
class McpDisabledTest {

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.data-dir", dataDir::toString);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private McpTools tools;
    @Autowired
    private McpServerStore store;
    @Autowired
    private AssistantRepository assistants;

    @Test
    void nothingIsOfferedAndTheConfigurationStays() throws Exception {
        store.save(new McpServer("mcps_1", "Shop", "https://shop.example/mcp", null, null, null,
                List.of(new McpTool("search", "d", Map.of("type", "object"), true, null)), 1, 1, 1));
        assistants.save(new Assistant("asst_mcp", 1, "Loja", null, "stub:stub-model", null, List.of(), Map.of(), null, null, null, true, null,
                List.of(new McpItem("shop", "mcps_1", List.of("search")))));

        mvc.perform(get("/mcp-servers")).andExpect(status().isNotFound());
        mvc.perform(post("/mcp-servers")).andExpect(status().isNotFound());
        assertThat(tools.tools(new McpSelection(List.of(new McpSelection.Server("shop", "mcps_1", List.of("search")))))).isEmpty();
        mvc.perform(get("/v1/assistants/asst_mcp")).andExpect(jsonPath("$.tools[0].server_id").value("mcps_1"));
    }

    @Test
    void theHostsOfTheFlowsAreNotAllowedHere() {
        assertThat(new McpSettings(true, List.of("grafana-mcp")).allowsHost("GRAFANA-MCP")).isTrue();
        assertThat(new McpSettings(true, List.of()).allowsHost("grafana-mcp")).isFalse();
    }
}
