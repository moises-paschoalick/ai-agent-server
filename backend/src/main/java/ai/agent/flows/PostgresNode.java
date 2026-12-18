package ai.agent.flows;

import com.zaxxer.hikari.HikariDataSource;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.namedparam.AbstractSqlParameterSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterUtils;
import org.springframework.jdbc.core.namedparam.ParsedSql;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.util.ArrayList;
import java.util.Base64;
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

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final JsonMapper JSON = JsonMapper.builder().build();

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
            c.setAutoCommit(false);
            try {
                if (readOnly) {
                    c.setReadOnly(true);
                }
                try (Statement s = c.createStatement()) {
                    if (readOnly) {
                        s.execute("SET TRANSACTION READ ONLY");
                    }
                    s.execute("SET LOCAL statement_timeout = " + Math.max(1, timeout.toMillis()));
                }
                try (PreparedStatement ps = c.prepareStatement(jdbcSql)) {
                    for (int i = 0; i < values.length; i++) {
                        ps.setObject(i + 1, values[i]);
                    }
                    ps.setMaxRows(maxRows + 1);
                    if (ps.execute()) {
                        ArrayNode rows = NODES.arrayNode();
                        boolean truncated = false;
                        try (ResultSet rs = ps.getResultSet()) {
                            while (rs.next()) {
                                if (rows.size() == maxRows) {
                                    truncated = true;
                                    break;
                                }
                                rows.add(row(rs));
                            }
                        }
                        msg.set("payload", rows);
                        msg.put("rowCount", rows.size());
                        msg.put("truncated", truncated);
                    } else {
                        msg.put("rowCount", ps.getUpdateCount());
                        msg.remove("truncated");
                    }
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new NodeFailure(message(e, timeout), e);
        }
        return NodeResult.to(0, msg);
    }

    private static String message(SQLException e, Duration timeout) {
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        if (state.equals("57014")) {
            return "The query passed the statement timeout of " + timeout.toMillis() + "ms (AGENT_FLOWS_POSTGRES_STATEMENT_TIMEOUT) and was cancelled";
        }
        if (state.equals("25006")) {
            return "The node is read-only and the SQL tried to write; turn off read-only in the node to allow writes ("
                    + e.getMessage() + ")";
        }
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return "Postgres: " + (root.getMessage() == null ? e.getMessage() : root.getMessage());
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

    private static ObjectNode row(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        ObjectNode row = NODES.objectNode();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            row.set(meta.getColumnLabel(i), value(rs, i, meta.getColumnTypeName(i)));
        }
        return row;
    }

    private static JsonNode value(ResultSet rs, int i, String type) throws SQLException {
        Object raw = rs.getObject(i);
        if (raw == null) {
            return NODES.nullNode();
        }
        return switch (type) {
            case "timestamptz" -> NODES.stringNode(rs.getObject(i, OffsetDateTime.class).toString());
            case "timestamp" -> NODES.stringNode(rs.getObject(i, LocalDateTime.class).toString());
            case "date" -> NODES.stringNode(rs.getObject(i, LocalDate.class).toString());
            case "time" -> NODES.stringNode(rs.getObject(i, LocalTime.class).toString());
            case "timetz" -> NODES.stringNode(rs.getObject(i, OffsetTime.class).toString());
            case "json", "jsonb" -> JSON.readTree(rs.getString(i));
            case "bytea" -> NODES.stringNode(Base64.getEncoder().encodeToString(rs.getBytes(i)));
            default -> type.startsWith("_") && raw instanceof Array array ? array(array) : simple(raw);
        };
    }

    private static JsonNode array(Array array) throws SQLException {
        ArrayNode out = NODES.arrayNode();
        for (Object item : (Object[]) array.getArray()) {
            out.add(item instanceof Object[] nested ? nestedArray(nested) : simple(item));
        }
        return out;
    }

    private static JsonNode nestedArray(Object[] items) {
        ArrayNode out = NODES.arrayNode();
        for (Object item : items) {
            out.add(item instanceof Object[] nested ? nestedArray(nested) : simple(item));
        }
        return out;
    }

    private static JsonNode simple(Object raw) {
        return switch (raw) {
            case null -> NODES.nullNode();
            case Boolean b -> NODES.booleanNode(b);
            case Short n -> NODES.numberNode(n.intValue());
            case Integer n -> NODES.numberNode(n);
            case Long n -> NODES.numberNode(n);
            case BigDecimal n -> NODES.numberNode(n);
            case BigInteger n -> NODES.numberNode(n);
            case Float n -> Float.isFinite(n) ? NODES.numberNode(n) : NODES.stringNode(n.toString());
            case Double n -> Double.isFinite(n) ? NODES.numberNode(n) : NODES.stringNode(n.toString());
            case byte[] bytes -> NODES.stringNode(Base64.getEncoder().encodeToString(bytes));
            case java.sql.Timestamp t -> NODES.stringNode(t.toInstant().toString());
            case java.sql.Date d -> NODES.stringNode(d.toLocalDate().toString());
            case PGobject o when ("json".equals(o.getType()) || "jsonb".equals(o.getType())) && o.getValue() != null -> JSON.readTree(o.getValue());
            default -> NODES.stringNode(raw.toString());
        };
    }
}
