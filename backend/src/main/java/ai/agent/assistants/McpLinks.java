package ai.agent.assistants;

import ai.agent.mcp.McpTool;

import java.util.List;
import java.util.Optional;

/** The MCP servers an assistant may point to. */
@FunctionalInterface
public interface McpLinks {

    /** The stored tools of a server; empty when it does not exist. */
    Optional<List<McpTool>> tools(String serverId);

    static McpLinks none() {
        return id -> Optional.empty();
    }
}
