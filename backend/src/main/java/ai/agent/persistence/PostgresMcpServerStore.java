package ai.agent.persistence;

import ai.agent.mcp.McpServer;
import ai.agent.mcp.McpServerStore;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.Optional;

/** MCP servers in {@code mcp_servers}, the credential encrypted inside {@code body}. */
public class PostgresMcpServerStore implements McpServerStore {

    private final JdbcClient jdbc;

    public PostgresMcpServerStore(PostgresDatabase database) {
        this.jdbc = database.jdbc();
    }

    @Override
    public List<McpServer> list() {
        return jdbc.sql("SELECT body FROM mcp_servers ORDER BY seq")
                .query((rs, n) -> Json.read(rs.getString(1), McpServer.class)).list();
    }

    @Override
    public Optional<McpServer> find(String id) {
        return jdbc.sql("SELECT body FROM mcp_servers WHERE id = ?").param(id)
                .query((rs, n) -> Json.read(rs.getString(1), McpServer.class)).optional();
    }

    @Override
    public void save(McpServer server) {
        jdbc.sql("""
                INSERT INTO mcp_servers (id, name, created_at, body) VALUES (?, ?, ?, ?::json)
                ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, body = EXCLUDED.body
                """).params(server.id(), server.name(), server.createdAt(), Json.write(server)).update();
    }

    @Override
    public boolean delete(String id) {
        return jdbc.sql("DELETE FROM mcp_servers WHERE id = ?").param(id).update() > 0;
    }
}
