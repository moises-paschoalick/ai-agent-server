package ai.agent.persistence;

import ai.agent.flows.FlowConnection;
import ai.agent.flows.FlowConnectionStore;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.Optional;

/** Connections in {@code flow_connections}, the secret encrypted inside {@code body}. */
public class PostgresFlowConnectionStore implements FlowConnectionStore {

    private final JdbcClient jdbc;

    public PostgresFlowConnectionStore(PostgresDatabase database) {
        this.jdbc = database.jdbc();
    }

    @Override
    public List<FlowConnection> list() {
        return jdbc.sql("SELECT body FROM flow_connections ORDER BY seq")
                .query((rs, n) -> Json.read(rs.getString(1), FlowConnection.class)).list();
    }

    @Override
    public Optional<FlowConnection> find(String id) {
        return jdbc.sql("SELECT body FROM flow_connections WHERE id = ?").param(id)
                .query((rs, n) -> Json.read(rs.getString(1), FlowConnection.class)).optional();
    }

    @Override
    public void save(FlowConnection connection) {
        jdbc.sql("""
                INSERT INTO flow_connections (id, name, created_at, body) VALUES (?, ?, ?, ?::json)
                ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, body = EXCLUDED.body
                """).params(connection.id(), connection.name(), connection.createdAt(), Json.write(connection)).update();
    }

    @Override
    public boolean delete(String id) {
        return jdbc.sql("DELETE FROM flow_connections WHERE id = ?").param(id).update() > 0;
    }
}
