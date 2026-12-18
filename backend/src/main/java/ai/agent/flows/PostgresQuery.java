package ai.agent.flows;

import org.postgresql.util.PGobject;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One statement on a Postgres connection, in its own transaction: read-only when asked (any write fails), with
 * {@code statement_timeout}, cut at {@code maxRows}. Rows come as JSON objects by column label. Shared by the Postgres
 * node and the table viewer, so both read values and report errors the same way.
 */
final class PostgresQuery {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * {@code maxCellChars} and {@code maxBytes}: 0 = no limit. {@code uniqueLabels}: a repeated column label gets a
     * suffix ({@code id_2}) instead of overwriting the first. {@code plain}: a plain statement, without parameters, so
     * a {@code ?} in the SQL (a jsonb operator) is not taken as one; only for SQL already checked to be one statement.
     */
    record Options(boolean readOnly, Duration timeout, int maxRows, int maxCellChars, long maxBytes, boolean uniqueLabels,
                   boolean plain) {

        static Options node(boolean readOnly, Duration timeout, int maxRows) {
            return new Options(readOnly, timeout, maxRows, 0, 0, false, false);
        }
    }

    record Cell(int row, String column) {}

    /** {@code query} false: a command, with {@code updateCount}. */
    record Result(boolean query, List<String> columns, ArrayNode rows, boolean truncated, List<Cell> truncatedCells, long updateCount) {}

    private PostgresQuery() {
    }

    static Result run(Connection c, String sql, Object[] values, Options options) throws SQLException {
        c.setAutoCommit(false);
        try {
            if (options.readOnly()) {
                c.setReadOnly(true);
            }
            try (Statement s = c.createStatement()) {
                if (options.readOnly()) {
                    s.execute("SET TRANSACTION READ ONLY");
                }
                s.execute("SET LOCAL statement_timeout = " + Math.max(1, options.timeout().toMillis()));
            }
            Result result;
            try (Statement ps = options.plain() ? c.createStatement() : c.prepareStatement(sql)) {
                if (options.plain() && values.length > 0) {
                    throw new IllegalArgumentException("A plain statement takes no parameters");
                }
                for (int i = 0; i < values.length; i++) {
                    ((PreparedStatement) ps).setObject(i + 1, values[i]);
                }
                ps.setMaxRows(options.maxRows() + 1);
                boolean query = options.plain() ? ps.execute(sql) : ((PreparedStatement) ps).execute();
                if (query) {
                    try (ResultSet rs = ps.getResultSet()) {
                        result = rows(rs, options);
                    }
                } else {
                    result = new Result(false, List.of(), NODES.arrayNode(), false, List.of(), ps.getUpdateCount());
                }
            }
            c.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            c.rollback();
            throw e;
        }
        // Hikari puts auto-commit and read-only back when the connection returns to the pool
    }

    private static Result rows(ResultSet rs, Options options) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        List<String> labels = labels(meta, options.uniqueLabels());
        ArrayNode rows = NODES.arrayNode();
        List<Cell> cut = new ArrayList<>();
        boolean truncated = false;
        long bytes = 2;
        while (rs.next()) {
            if (rows.size() == options.maxRows()) {
                truncated = true;
                break;
            }
            ObjectNode row = NODES.objectNode();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                JsonNode v = value(rs, i, meta.getColumnTypeName(i));
                if (options.maxCellChars() > 0 && v.isString() && v.stringValue().length() > options.maxCellChars()) {
                    v = NODES.stringNode(v.stringValue().substring(0, options.maxCellChars()));
                    cut.add(new Cell(rows.size(), labels.get(i - 1)));
                }
                row.set(labels.get(i - 1), v);
            }
            if (options.maxBytes() > 0) {
                bytes += row.toString().getBytes(StandardCharsets.UTF_8).length + 1;
                if (bytes > options.maxBytes()) {
                    truncated = true;
                    int index = rows.size();
                    cut.removeIf(cell -> cell.row() == index);
                    break;
                }
            }
            rows.add(row);
        }
        return new Result(true, labels, rows, truncated, cut, rows.size());
    }

    private static List<String> labels(ResultSetMetaData meta, boolean unique) throws SQLException {
        List<String> labels = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            String label = meta.getColumnLabel(i);
            if (unique) {
                String base = label;
                for (int n = 2; !seen.add(label); n++) {
                    label = base + "_" + n;
                }
            }
            labels.add(label);
        }
        return labels;
    }

    /** The error for the user: the timeout and a write in read-only by name, otherwise the driver's root message. */
    static String message(SQLException e, Duration timeout, String readOnlyHint) {
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        if (state.equals("57014")) {
            return "The query passed the statement timeout of " + timeout.toMillis() + "ms (AGENT_FLOWS_POSTGRES_STATEMENT_TIMEOUT) and was cancelled";
        }
        if (state.equals("25006")) {
            return readOnlyHint + " (" + e.getMessage() + ")";
        }
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return "Postgres: " + (root.getMessage() == null ? e.getMessage() : root.getMessage());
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
