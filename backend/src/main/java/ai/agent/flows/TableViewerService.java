package ai.agent.flows;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterUtils;
import org.springframework.jdbc.core.namedparam.ParsedSql;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Read-only view of the tables of a Postgres flow connection: catalog, rows with filters, exact count and one read
 * statement. Names of schemas, tables and columns are taken from the catalog and quoted, never from the request text;
 * filter values go as parameters. Everything runs on the viewer's own pool, in read-only transactions with the
 * statement timeout; after an editor statement the session is discarded, so nothing it set reaches the next query.
 */
@Slf4j
public class TableViewerService {

    static final int DEFAULT_LIMIT = 50;
    static final int MAX_LIMIT = 200;
    static final int MAX_CELL_CHARS = 10_000;
    private static final int CATALOG_MAX_ROWS = 10_000;
    private static final Object[] NONE = new Object[0];
    private static final String READ_ONLY_HINT = "The table viewer is read-only and the SQL tried to write";

    private static final String VISIBLE_SCHEMA = """
            n.nspname NOT IN ('pg_catalog', 'information_schema') AND n.nspname NOT LIKE 'pg\\_toast%'
            AND n.nspname NOT LIKE 'pg\\_temp\\_%' AND has_schema_privilege(n.oid, 'USAGE')""";
    private static final String SCHEMAS_SQL = "SELECT n.nspname AS name FROM pg_namespace n WHERE " + VISIBLE_SCHEMA + " ORDER BY n.nspname";
    private static final String SCHEMA_SQL = "SELECT n.nspname AS name FROM pg_namespace n WHERE " + VISIBLE_SCHEMA + " AND n.nspname = ?";
    private static final String RELATIONS_SQL = """
            SELECT c.relname AS name,
                   CASE c.relkind WHEN 'v' THEN 'view' WHEN 'm' THEN 'materialized_view' WHEN 'f' THEN 'foreign_table'
                                  ELSE 'table' END AS kind,
                   CASE WHEN c.relkind IN ('r', 'm') AND c.reltuples >= 0 THEN c.reltuples::bigint END AS estimated_rows
            FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = ? AND c.relkind IN ('r', 'p', 'v', 'm', 'f') AND NOT c.relispartition
              AND has_table_privilege(c.oid, 'SELECT')""";
    private static final String COLUMNS_SQL = """
            SELECT a.attname AS name, format_type(a.atttypid, a.atttypmod) AS type, NOT a.attnotnull AS nullable,
                   pg_get_expr(d.adbin, d.adrelid) AS "default", array_position(pk.conkey, a.attnum) AS pk_position
            FROM pg_attribute a
            JOIN pg_class c ON c.oid = a.attrelid
            JOIN pg_namespace n ON n.oid = c.relnamespace
            LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
            LEFT JOIN pg_constraint pk ON pk.conrelid = c.oid AND pk.contype = 'p'
            WHERE n.nspname = ? AND c.relname = ? AND a.attnum > 0 AND NOT a.attisdropped
            ORDER BY a.attnum""";
    private static final String FOREIGN_KEYS_SQL = """
            SELECT con.conname AS name,
                   ARRAY(SELECT a.attname FROM unnest(con.conkey) WITH ORDINALITY k(num, i)
                         JOIN pg_attribute a ON a.attrelid = con.conrelid AND a.attnum = k.num ORDER BY k.i)::text[] AS columns,
                   fn.nspname AS ref_schema, fc.relname AS ref_table,
                   ARRAY(SELECT a.attname FROM unnest(con.confkey) WITH ORDINALITY k(num, i)
                         JOIN pg_attribute a ON a.attrelid = con.confrelid AND a.attnum = k.num ORDER BY k.i)::text[] AS ref_columns
            FROM pg_constraint con
            JOIN pg_class c ON c.oid = con.conrelid JOIN pg_namespace n ON n.oid = c.relnamespace
            JOIN pg_class fc ON fc.oid = con.confrelid JOIN pg_namespace fn ON fn.oid = fc.relnamespace
            WHERE con.contype = 'f' AND n.nspname = ? AND c.relname = ?
            ORDER BY con.conname""";
    private static final String INDEXES_SQL = """
            SELECT i.relname AS name,
                   ARRAY(SELECT pg_get_indexdef(x.indexrelid, k, true) FROM generate_series(1, x.indnkeyatts) k)::text[] AS columns,
                   x.indisunique AS "unique", x.indisprimary AS "primary"
            FROM pg_index x
            JOIN pg_class i ON i.oid = x.indexrelid
            JOIN pg_class c ON c.oid = x.indrelid JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = ? AND c.relname = ?
            ORDER BY i.relname""";

    private final FlowConnectionService connections;
    private final PostgresPools pools;
    private final FlowSettings settings;
    private final AuditLog audit;

    public TableViewerService(FlowConnectionService connections, PostgresPools pools, FlowSettings settings, AuditLog audit) {
        this.connections = connections;
        this.pools = pools;
        this.settings = settings;
        this.audit = audit;
    }

    public List<JsonNode> schemas(String connectionId) {
        return withConnection(connectionId, false, c -> list(catalog(c, SCHEMAS_SQL)));
    }

    public List<JsonNode> tables(String connectionId, String schema) {
        return withConnection(connectionId, false, c -> {
            requireSchema(c, schema);
            return list(catalog(c, RELATIONS_SQL + " ORDER BY c.relname", schema));
        });
    }

    public TableViewerViews.Structure structure(String connectionId, String schema, String table) {
        return withConnection(connectionId, false, c -> {
            Relation r = relation(c, schema, table);
            return new TableViewerViews.Structure("table", r.schema(), r.name(), r.kind(), r.estimatedRows(), r.columnsView(),
                    catalog(c, FOREIGN_KEYS_SQL, r.schema(), r.name()), catalog(c, INDEXES_SQL, r.schema(), r.name()));
        });
    }

    public TableViewerViews.Rows rows(String connectionId, String schema, String table, TableViewerViews.RowsRequest request) {
        TableViewerViews.RowsRequest r = request == null ? new TableViewerViews.RowsRequest(null, null, null, null, null) : request;
        int limit = r.limit() == null ? DEFAULT_LIMIT : r.limit();
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ValidationException("limit must be between 1 and " + MAX_LIMIT + ".");
        }
        int offset = r.offset() == null ? 0 : r.offset();
        if (offset < 0) {
            throw new ValidationException("offset cannot be negative.");
        }
        String direction = direction(r.direction());
        return audited("rows", connectionId, schema, table, res -> (long) res.rows().size(), () ->
                withConnection(connectionId, false, c -> {
                    Relation rel = relation(c, schema, table);
                    Where where = where(rel, r.filters());
                    List<String> order = new ArrayList<>();
                    if (r.orderBy() != null) {
                        String column = rel.column(r.orderBy());
                        order.add(quote(column) + " " + direction);
                        rel.primaryKey().stream().filter(k -> !k.equals(column)).forEach(k -> order.add(quote(k)));
                    } else {
                        rel.primaryKey().forEach(k -> order.add(quote(k) + " " + direction));
                    }
                    String sql = "SELECT * FROM " + rel.qualified() + where.sql()
                            + (order.isEmpty() ? "" : " ORDER BY " + String.join(", ", order))
                            + " LIMIT " + (limit + 1) + " OFFSET " + offset;
                    long start = System.nanoTime();
                    PostgresQuery.Result result = PostgresQuery.run(c, sql, where.values(), viewerOptions(limit, false));
                    return new TableViewerViews.Rows("rows", rel.columnNames(), result.rows(), limit, offset, result.truncated(),
                            TableViewerViews.Cell.of(result.truncatedCells()), millis(start));
                }));
    }

    public TableViewerViews.Count count(String connectionId, String schema, String table, TableViewerViews.CountRequest request) {
        List<TableViewerViews.Filter> filters = request == null ? null : request.filters();
        return audited("count", connectionId, schema, table, res -> 1L, () ->
                withConnection(connectionId, false, c -> {
                    Relation rel = relation(c, schema, table);
                    Where where = where(rel, filters);
                    long start = System.nanoTime();
                    PostgresQuery.Result result = PostgresQuery.run(c, "SELECT count(*) AS count FROM " + rel.qualified() + where.sql(),
                            where.values(), viewerOptions(1, false));
                    return new TableViewerViews.Count("count", result.rows().get(0).get("count").asLong(), millis(start));
                }));
    }

    public TableViewerViews.QueryResult query(String connectionId, TableViewerViews.QueryRequest request) {
        String sql = request == null ? null : request.sql();
        SqlStatementGuard.check(sql); // before the connection: a refused statement never reaches the database
        Map<String, String> params = request.params();
        boolean named = params != null && !params.isEmpty();
        String jdbcSql;
        Object[] values;
        if (named) {
            // The node's way: :name filled by a parameter, never pasted into the SQL
            ParsedSql parsed = NamedParameterUtils.parseSqlStatement(sql);
            List<String> missing = PostgresNode.parameterNames(parsed).stream().filter(n -> !params.containsKey(n)).toList();
            if (!missing.isEmpty()) {
                throw new ValidationException("No value for " + missing.stream().map(n -> ":" + n).collect(java.util.stream.Collectors.joining(", ")), "params");
            }
            MapSqlParameterSource source = new MapSqlParameterSource(new LinkedHashMap<>(params));
            jdbcSql = NamedParameterUtils.substituteNamedParameters(parsed, source);
            values = NamedParameterUtils.buildValueArray(parsed, source, null);
        } else {
            jdbcSql = sql;
            values = NONE;
        }
        return audited("query", connectionId, null, null, res -> (long) res.rows().size(), () ->
                withConnection(connectionId, true, c -> {
                    long start = System.nanoTime();
                    PostgresQuery.Result result = PostgresQuery.run(c, jdbcSql, values, viewerOptions(settings.postgresMaxRows(), true, !named));
                    return new TableViewerViews.QueryResult("query_result", result.columns(), result.rows(), result.truncated(),
                            TableViewerViews.Cell.of(result.truncatedCells()), millis(start));
                }));
    }

    // --- connection, audit and errors

    @FunctionalInterface
    private interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    private <T> T withConnection(String connectionId, boolean editor, Work<T> work) {
        FlowConnection connection = connections.get(connectionId);
        if (connection.type() != FlowConnection.Type.POSTGRES) {
            throw new ValidationException("Only Postgres connections have tables; '" + connection.name() + "' is an http connection.");
        }
        connections.refuseServerDatabase(connection);
        ExecutionSecrets secrets = new ExecutionSecrets();
        String password;
        try {
            password = connections.secret(connection, secrets);
        } catch (NodeFailure e) {
            throw new ValidationException(e.getMessage());
        }
        HikariDataSource pool = pools.viewerPool(connection, password);
        try (Connection c = pool.getConnection()) {
            try {
                return work.run(c);
            } finally {
                if (editor) {
                    discard(pool, c);
                }
            }
        } catch (SQLException e) {
            throw new ValidationException(secrets.mask(message(e)));
        }
    }

    /** Undoes what an editor statement set in the session (set_config, role, search_path, temp tables). */
    private static void discard(HikariDataSource pool, Connection c) {
        try {
            c.setAutoCommit(true);
            try (Statement s = c.createStatement()) {
                s.execute("DISCARD ALL");
                s.execute(PostgresPools.VIEWER_SESSION_SQL);
            }
        } catch (SQLException e) {
            log.debug("Session of a viewer connection not discarded, closing it: {}", e.getMessage());
            pool.evictConnection(c);
        }
    }

    private String message(SQLException e) {
        String message = PostgresQuery.message(e, settings.postgresStatementTimeout(), READ_ONLY_HINT);
        return message.toLowerCase(Locale.ROOT).contains("password authentication failed") ? "Authentication failed: " + message : message;
    }

    private <T> T audited(String kind, String connectionId, String schema, String table, Function<T, Long> rows, Supplier<T> read) {
        long start = System.nanoTime();
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("connection_id", connectionId);
        detail.put("kind", kind);
        if (schema != null) {
            detail.put("schema", schema);
        }
        if (table != null) {
            detail.put("table", table);
        }
        try {
            T result = read.get();
            detail.put("rows", rows.apply(result));
            record(start, "success", detail);
            return result;
        } catch (RuntimeException e) {
            record(start, "error", detail);
            throw e;
        }
    }

    private void record(long start, String outcome, Map<String, Object> detail) {
        audit.record(AuditEvent.of(AuditEvent.DB_QUERY).withTool(null, millis(start)).withOutcome(outcome, null).withDetail(detail));
    }

    private static long millis(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    // --- catalog

    private record Relation(String schema, String name, String kind, Long estimatedRows, ArrayNode columns, List<String> primaryKey) {

        String qualified() {
            return quote(schema) + "." + quote(name);
        }

        List<String> columnNames() {
            List<String> names = new ArrayList<>();
            columns.forEach(col -> names.add(col.get("name").asString()));
            return names;
        }

        /** The column as the catalog names it; 404 when the table has none with that name. */
        String column(String requested) {
            return columnNames().stream().filter(n -> n.equals(requested)).findFirst()
                    .orElseThrow(() -> new NotFoundException("No column '" + requested + "' in " + schema + "." + name + "."));
        }

        ArrayNode columnsView() {
            ArrayNode view = columns.deepCopy();
            view.forEach(col -> {
                ObjectNode o = (ObjectNode) col;
                o.put("primary_key", !o.get("pk_position").isNull());
                o.remove("pk_position");
            });
            return view;
        }
    }

    private ArrayNode catalog(Connection c, String sql, Object... values) throws SQLException {
        return PostgresQuery.run(c, sql, values, new PostgresQuery.Options(true, settings.postgresStatementTimeout(), CATALOG_MAX_ROWS,
                0, 0, false, false)).rows();
    }

    private static List<JsonNode> list(ArrayNode rows) {
        List<JsonNode> list = new ArrayList<>();
        rows.forEach(list::add);
        return list;
    }

    private void requireSchema(Connection c, String schema) throws SQLException {
        if (catalog(c, SCHEMA_SQL, schema).isEmpty()) {
            throw new NotFoundException("No schema '" + schema + "' visible to the connection's user.");
        }
    }

    private Relation relation(Connection c, String schema, String table) throws SQLException {
        requireSchema(c, schema);
        ArrayNode found = catalog(c, RELATIONS_SQL + " AND c.relname = ?", schema, table);
        if (found.isEmpty()) {
            throw new NotFoundException("No table or view '" + table + "' in schema '" + schema + "' visible to the connection's user.");
        }
        JsonNode r = found.get(0);
        ArrayNode columns = catalog(c, COLUMNS_SQL, schema, table);
        List<JsonNode> keys = new ArrayList<>();
        columns.forEach(col -> {
            if (!col.get("pk_position").isNull()) {
                keys.add(col);
            }
        });
        keys.sort(Comparator.comparingInt(col -> col.get("pk_position").asInt()));
        Long estimated = r.get("estimated_rows").isNull() ? null : r.get("estimated_rows").asLong();
        return new Relation(schema, r.get("name").asString(), r.get("kind").asString(), estimated, columns,
                keys.stream().map(col -> col.get("name").asString()).toList());
    }

    // --- filters

    private record Where(String sql, Object[] values) {}

    private static Where where(Relation rel, List<TableViewerViews.Filter> filters) {
        if (filters == null || filters.isEmpty()) {
            return new Where("", NONE);
        }
        List<String> parts = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        for (TableViewerViews.Filter f : filters) {
            if (f == null || f.column() == null || f.op() == null) {
                throw new ValidationException("Each filter needs column and op.");
            }
            String column = quote(rel.column(f.column()));
            String op = f.op().strip().toLowerCase(Locale.ROOT);
            switch (op) {
                case "is_null" -> parts.add(column + " IS NULL");
                case "not_null" -> parts.add(column + " IS NOT NULL");
                case "contains" -> {
                    parts.add(column + "::text ILIKE ? ESCAPE '\\'");
                    values.add("%" + likeEscape(value(f)) + "%");
                }
                default -> {
                    String sqlOp = switch (op) {
                        case "eq" -> "=";
                        case "neq" -> "<>";
                        case "lt" -> "<";
                        case "lte" -> "<=";
                        case "gt" -> ">";
                        case "gte" -> ">=";
                        default -> throw new ValidationException("Filter op must be eq, neq, lt, lte, gt, gte, contains, is_null "
                                + "or not_null, got '" + f.op() + "'.");
                    };
                    parts.add(column + " " + sqlOp + " ?");
                    values.add(value(f)); // text, typed by the server from the column (stringtype=unspecified)
                }
            }
        }
        return new Where(" WHERE " + String.join(" AND ", parts), values.toArray());
    }

    private static String value(TableViewerViews.Filter f) {
        JsonNode v = f.value();
        if (v == null || v.isNull() || v.isMissingNode()) {
            throw new ValidationException("The filter on '" + f.column() + "' with op " + f.op() + " needs a value.");
        }
        return v.isString() ? v.stringValue() : v.isValueNode() ? v.asString() : v.toString();
    }

    private static String likeEscape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String direction(String direction) {
        String d = Optional.ofNullable(direction).map(s -> s.strip().toLowerCase(Locale.ROOT)).orElse("asc");
        if (!d.equals("asc") && !d.equals("desc")) {
            throw new ValidationException("direction must be asc or desc, got '" + direction + "'.");
        }
        return d.toUpperCase(Locale.ROOT);
    }

    private PostgresQuery.Options viewerOptions(int maxRows, boolean editor) {
        return viewerOptions(maxRows, editor, editor);
    }

    private PostgresQuery.Options viewerOptions(int maxRows, boolean uniqueLabels, boolean plain) {
        return new PostgresQuery.Options(true, settings.postgresStatementTimeout(), maxRows, MAX_CELL_CHARS, settings.maxMsgBytes(),
                uniqueLabels, plain);
    }

    /** An identifier in double quotes, inner quotes doubled. Only names read from the catalog come here. */
    static String quote(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }
}
