package ai.agent.mcp;

import java.util.List;
import java.util.Optional;

/** The MCP servers, with their credentials encrypted. */
public interface McpServerStore {

    List<McpServer> list();

    Optional<McpServer> find(String id);

    void save(McpServer server);

    boolean delete(String id);
}
