package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import tools.jackson.databind.node.ArrayNode;

import java.util.List;
import java.util.Map;

/** JSON of the table viewer under /flow-connections/{id}. */
public final class TableViewerViews {

    private TableViewerViews() {
    }

    /** {@code op}: eq, neq, lt, lte, gt, gte, contains, is_null or not_null; {@code value} unused by the last two. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Filter(String column, String op, JsonNode value) {}

    /** Body of POST .../rows. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record RowsRequest(Integer limit, Integer offset, String orderBy, String direction, List<Filter> filters) {}

    /** Body of POST .../count. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record CountRequest(List<Filter> filters) {}

    /**
     * Body of POST /flow-connections/{id}/query. {@code params}: values for the {@code :name} parameters, as a Postgres
     * node passes them (Run in the node's panel); without it the SQL goes as it is, so {@code ?} and {@code :} are text.
     */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record QueryRequest(String sql, Map<String, String> params) {
        public QueryRequest(String sql) {
            this(sql, null);
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Cell(int row, String column) {

        static List<Cell> of(List<PostgresQuery.Cell> cells) {
            return cells.stream().map(c -> new Cell(c.row(), c.column())).toList();
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Structure(String object, String schema, String name, String kind, Long estimatedRows, ArrayNode columns,
                            ArrayNode foreignKeys, ArrayNode indexes) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Rows(String object, List<String> columns, ArrayNode rows, int limit, int offset, boolean hasMore,
                       List<Cell> truncatedCells, long durationMs) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Count(String object, long count, long durationMs) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record QueryResult(String object, List<String> columns, ArrayNode rows, boolean truncated, List<Cell> truncatedCells,
                              long durationMs) {}
}
