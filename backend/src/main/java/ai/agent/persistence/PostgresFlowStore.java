package ai.agent.persistence;

import ai.agent.flows.Flow;
import ai.agent.flows.FlowStore;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.Optional;

/** Flows in {@code flows}, draft and versions inside {@code body}; deleting one deletes its executions. */
public class PostgresFlowStore implements FlowStore {

    private final JdbcClient jdbc;

    public PostgresFlowStore(PostgresDatabase database) {
        this.jdbc = database.jdbc();
    }

    @Override
    public List<Flow> list() {
        return jdbc.sql("SELECT body FROM flows ORDER BY seq").query((rs, n) -> Json.read(rs.getString(1), Flow.class)).list();
    }

    @Override
    public Optional<Flow> find(String id) {
        return jdbc.sql("SELECT body FROM flows WHERE id = ?").param(id)
                .query((rs, n) -> Json.read(rs.getString(1), Flow.class)).optional();
    }

    @Override
    public void save(Flow flow) {
        jdbc.sql("""
                INSERT INTO flows (id, created_at, body) VALUES (?, ?, ?::json)
                ON CONFLICT (id) DO UPDATE SET body = EXCLUDED.body
                """).params(flow.id(), flow.createdAt(), Json.write(flow)).update();
    }

    @Override
    public boolean delete(String id) {
        return jdbc.sql("DELETE FROM flows WHERE id = ?").param(id).update() > 0;
    }
}
