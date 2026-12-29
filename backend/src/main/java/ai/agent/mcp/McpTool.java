package ai.agent.mcp;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.Map;

/**
 * A tool as the MCP server described it when someone last accepted its list: this copy, and not what the server says
 * now, is what the model gets. {@code readOnly} is the server's own word. {@code problem}: why it cannot be used, or null.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record McpTool(String name, String description, Map<String, Object> parameters, boolean readOnly, String problem) {

    public boolean available() {
        return problem == null;
    }
}
