package ai.agent.flows;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.jdbc.core.namedparam.AbstractSqlParameterSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterUtils;
import org.springframework.jdbc.core.namedparam.ParsedSql;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Runs {@code sql} on a Postgres {@code connection}, with named parameters ({@code :name}) filled from {@code params}
 * (expressions) and sent as parameters, never as text: an expression in the SQL itself is refused. Read-only by
 * default ({@code read_only}), in a read-only transaction; every statement has {@code statement_timeout}. A query goes
 * out with {@code msg.payload} = the rows, {@code msg.rowCount} and {@code msg.truncated}; a command with
 * {@code msg.rowCount}.
 */
public class PostgresNode implements FlowNodeType {

    private final FlowConnectionService connections;
    private final PostgresPools pools;
    private final FlowSettings settings;

    public PostgresNode(FlowConnectionService connections, PostgresPools pools, FlowSettings settings) {
        this.connections = connections;
        this.pools = pools;
        this.settings = settings;
    }

    @Override
    public String type() {
        return "postgres";
    }

    @Override
    public List<String> validate(JsonNode config) {
        List<String> problems = new ArrayList<>();
        if (config == null || !config.isObject()) {
            problems.add("needs connection and sql");
            return problems;
        }
        String connection = config.path("connection").asString("");
        if (connection.isEmpty()) {
            problems.add("needs a connection");
        } else {
            connections.list().stream().filter(c -> c.id().equals(connection)).findFirst().ifPresentOrElse(
                    c -> {
                        if (c.type() != FlowConnection.Type.POSTGRES) {
                            problems.add("connection '" + connection + "' is not a postgres connection");
                        }
                    },
                    () -> problems.add("connection '" + connection + "' does not exist"));
        }
        String sql = config.path("sql").asString("");
        if (sql.isBlank()) {
            problems.add("needs sql");
            return problems;
        }
        if (sql.contains("{{")) {
            problems.add("sql cannot have expressions: pass values as :name parameters in params");
        }
        JsonNode params = config.get("params");
        if (params != null && !params.isNull() && !params.isObject()) {
            problems.add("params must be an object of name to value");
            return problems;
        }
        ParsedSql parsed = NamedParameterUtils.parseSqlStatement(sql);
        for (String name : parameterNames(parsed)) {
            if (params == null || !params.has(name)) {
                problems.add("sql uses :" + name + " but params has no '" + name + "'");
            }
        }
        JsonNode readOnly = config.get("read_only");
        if (readOnly != null && !readOnly.isNull() && !readOnly.isBoolean()) {
            problems.add("read_only must be true or false");
        }
        return problems;
    }

    /** The names of the :name parameters, in order, each once. */
    static List<String> parameterNames(ParsedSql parsed) {
        List<String> names = new ArrayList<>();
        NamedParameterUtils.buildValueArray(parsed, new AbstractSqlParameterSource() {
            @Override
            public boolean hasValue(String name) {
                return true;
            }

            @Override
            public Object getValue(String name) {
                if (!names.contains(name)) {
                    names.add(name);
                }
                return null;
            }
        }, null);
        return names;
    }

    @Override
    public NodeResult run(ObjectNode msg, JsonNode config, NodeContext ctx) {
        String connectionId = config.path("connection").asString("");
        FlowConnection connection = connections.list().stream().filter(c -> c.id().equals(connectionId)).findFirst()
                .orElseThrow(() -> new NodeFailure("The connection '" + connectionId + "' no longer exists"));
        connections.refuseServerDatabase(connection);
        String password = connections.secret(connection, ctx.secrets());
        HikariDataSource pool = pools.pool(connection, password);

        MapSqlParameterSource params = new MapSqlParameterSource();
        JsonNode p = config.get("params");
        if (p != null && p.isObject()) {
            for (Map.Entry<String, JsonNode> e : p.properties()) {
                params.addValue(e.getKey(), parameter(ctx.expressions().resolve(e.getValue(), msg)));
            }
        }
        String sql = config.get("sql").stringValue();
        ParsedSql parsed = NamedParameterUtils.parseSqlStatement(sql);
        String jdbcSql = NamedParameterUtils.substituteNamedParameters(parsed, params);
        Object[] values = NamedParameterUtils.buildValueArray(parsed, params, null);
        boolean readOnly = !config.has("read_only") || config.get("read_only").isNull() || config.get("read_only").asBoolean();
        Duration timeout = FlowConnectionService.timeout(settings.postgresStatementTimeout(), ctx.remaining());
        if (timeout.isZero()) {
            throw new NodeFailure("No time left in the flow for the query");
        }
        int maxRows = settings.postgresMaxRows();

        try (Connection c = pool.getConnection()) {
            PostgresQuery.Result r = PostgresQuery.run(c, jdbcSql, values, PostgresQuery.Options.node(readOnly, timeout, maxRows));
            if (r.query()) {
                msg.set("payload", r.rows());
                msg.put("rowCount", r.rows().size());
                msg.put("truncated", r.truncated());
            } else {
                msg.put("rowCount", r.updateCount());
                msg.remove("truncated");
            }
        } catch (SQLException e) {
            throw new NodeFailure(PostgresQuery.message(e, timeout,
                    "The node is read-only and the SQL tried to write; turn off read-only in the node to allow writes"), e);
        }
        return NodeResult.to(0, msg);
    }

    private static Object parameter(JsonNode v) {
        if (v == null || v.isNull() || v.isMissingNode()) {
            return null;
        }
        if (v.isString()) {
            return v.stringValue();
        }
        if (v.isBoolean()) {
            return v.booleanValue();
        }
        if (v.isIntegralNumber()) {
            BigInteger big = v.bigIntegerValue();
            return big.bitLength() < 64 ? (Object) big.longValue() : new BigDecimal(big);
        }
        if (v.isNumber()) {
            return v.decimalValue();
        }
        return v.toString(); // objects and lists as JSON text: cast with :name::jsonb
    }
}
