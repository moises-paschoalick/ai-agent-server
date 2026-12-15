package ai.agent.persistence;

import ai.agent.flows.FlowExecution;
import ai.agent.flows.FlowExecutionStore;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.Optional;

/** Executions in {@code flow_executions}; foreign keys delete them with their flow and their thread. */
public class PostgresFlowExecutionStore implements FlowExecutionStore {

    private final JdbcClient jdbc;

    public PostgresFlowExecutionStore(PostgresDatabase database) {
        this.jdbc = database.jdbc();
    }

    @Override
    public void save(FlowExecution e) {
        jdbc.sql("""
                INSERT INTO flow_executions (id, flow_id, flow_version, thread_id, run_id, tool_call_id, status, started_at, body)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::json)
                """)
                .params(e.id(), e.flowId(), e.flowVersion(), e.threadId(), e.runId(), e.toolCallId(), e.status().json(),
                        e.startedAt(), Json.write(e))
                .update();
    }

    @Override
    public Optional<FlowExecution> find(String flowId, String id) {
        return jdbc.sql("SELECT body FROM flow_executions WHERE flow_id = ? AND id = ?").params(flowId, id)
                .query((rs, n) -> Json.read(rs.getString(1), FlowExecution.class)).optional();
    }

    @Override
    public List<FlowExecution> list(String flowId, boolean onlyErrors, int limit) {
        String errors = onlyErrors ? " AND status <> 'success'" : "";
        return jdbc.sql("SELECT body FROM flow_executions WHERE flow_id = ?" + errors + " ORDER BY seq DESC LIMIT ?")
                .params(flowId, limit)
                .query((rs, n) -> Json.read(rs.getString(1), FlowExecution.class)).list();
    }

    @Override
    public Optional<FlowExecution> findByToolCall(String runId, String toolCallId) {
        if (runId == null || toolCallId == null) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT body FROM flow_executions WHERE run_id = ? AND tool_call_id = ? ORDER BY seq LIMIT 1")
                .params(runId, toolCallId)
                .query((rs, n) -> Json.read(rs.getString(1), FlowExecution.class)).optional();
    }

    @Override
    public void deleteThread(String threadId) {
        jdbc.sql("DELETE FROM flow_executions WHERE thread_id = ?").param(threadId).update();
    }

    @Override
    public void deleteFlow(String flowId) {
        jdbc.sql("DELETE FROM flow_executions WHERE flow_id = ?").param(flowId).update();
    }

    @Override
    public int deleteStartedBefore(long epochSecond) {
        return jdbc.sql("DELETE FROM flow_executions WHERE started_at < ?").param(epochSecond).update();
    }
}
