package ai.agent.flows;

import ai.agent.api.v1.dto.ListResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** The table viewer: read-only, on the Postgres flow connections. Off (404) with AGENT_FLOWS_ENABLED=false. */
@RestController
@RequestMapping("/flow-connections/{id}")
@ConditionalOnProperty(name = "agent.flows.enabled", havingValue = "true", matchIfMissing = true)
public class TableViewerController {

    private final TableViewerService viewer;

    public TableViewerController(TableViewerService viewer) {
        this.viewer = viewer;
    }

    @GetMapping("/schemas")
    public ListResponse<JsonNode> schemas(@PathVariable String id) {
        return FlowController.list(viewer.schemas(id));
    }

    @GetMapping("/schemas/{schema}/tables")
    public ListResponse<JsonNode> tables(@PathVariable String id, @PathVariable String schema) {
        return FlowController.list(viewer.tables(id, schema));
    }

    @GetMapping("/schemas/{schema}/tables/{table}")
    public TableViewerViews.Structure structure(@PathVariable String id, @PathVariable String schema, @PathVariable String table) {
        return viewer.structure(id, schema, table);
    }

    @PostMapping("/schemas/{schema}/tables/{table}/rows")
    public TableViewerViews.Rows rows(@PathVariable String id, @PathVariable String schema, @PathVariable String table,
                                      @RequestBody(required = false) TableViewerViews.RowsRequest body) {
        return viewer.rows(id, schema, table, body);
    }

    @PostMapping("/schemas/{schema}/tables/{table}/count")
    public TableViewerViews.Count count(@PathVariable String id, @PathVariable String schema, @PathVariable String table,
                                        @RequestBody(required = false) TableViewerViews.CountRequest body) {
        return viewer.count(id, schema, table, body);
    }

    @PostMapping("/query")
    public TableViewerViews.QueryResult query(@PathVariable String id, @RequestBody(required = false) TableViewerViews.QueryRequest body) {
        return viewer.query(id, body);
    }
}
