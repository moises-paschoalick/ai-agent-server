package ai.agent.engine;

import java.util.List;

/** The tools of MCP servers an execution may use: they come from the assistant, never from what the model asks. */
public record McpSelection(List<Server> servers) {

    /** {@code label}: the start of the names the model sees. */
    public record Server(String label, String serverId, List<String> allowedTools) {}

    private static final McpSelection NONE = new McpSelection(List.of());

    public McpSelection {
        servers = servers == null ? List.of() : List.copyOf(servers);
    }

    public static McpSelection none() {
        return NONE;
    }
}
