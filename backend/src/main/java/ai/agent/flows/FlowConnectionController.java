package ai.agent.flows;

import ai.agent.api.v1.dto.DeletedResponse;
import ai.agent.api.v1.dto.ListResponse;
import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.util.Map;

/** Connections of the HTTP and Postgres nodes. Secrets go in, never out. Off (404) with AGENT_FLOWS_ENABLED=false. */
@RestController
@RequestMapping("/flow-connections")
@ConditionalOnProperty(name = "agent.flows.enabled", havingValue = "true", matchIfMissing = true)
public class FlowConnectionController {

    private final FlowConnectionService connections;
    private final AuditLog audit;

    public FlowConnectionController(FlowConnectionService connections, AuditLog audit) {
        this.connections = connections;
        this.audit = audit;
    }

    @GetMapping
    public ListResponse<FlowConnectionViews.View> list() {
        return FlowController.list(connections.list().stream().map(FlowConnectionViews.View::of).toList());
    }

    @PostMapping
    public FlowConnectionViews.View create(@RequestBody(required = false) FlowConnectionViews.Request body) {
        FlowConnection c = connections.create(body);
        record("flow_connection_created", c.id());
        return FlowConnectionViews.View.of(c);
    }

    @GetMapping("/{id}")
    public FlowConnectionViews.View get(@PathVariable String id) {
        return FlowConnectionViews.View.of(connections.get(id));
    }

    @PutMapping("/{id}")
    public FlowConnectionViews.View update(@PathVariable String id, @RequestBody(required = false) FlowConnectionViews.Request body) {
        FlowConnection c = connections.update(id, body);
        record("flow_connection_updated", id);
        return FlowConnectionViews.View.of(c);
    }

    @DeleteMapping("/{id}")
    public DeletedResponse delete(@PathVariable String id) {
        connections.delete(id);
        record("flow_connection_deleted", id);
        return new DeletedResponse(id, "flow_connection", true);
    }

    /**
     * Tests settings before saving them: the body is the same as to create or update. {@code id}: the connection being
     * edited, whose saved secret is used when the body leaves it empty. {@code path}: for HTTP, the path of the GET.
     */
    @PostMapping("/test")
    public FlowConnectionViews.TestResult testDraft(@RequestParam(required = false) String id, @RequestParam(required = false) String path,
                                                    @RequestBody(required = false) FlowConnectionViews.Request body) {
        return connections.testDraft(id, body, path);
    }

    /** HTTP: a GET on {@code path} (body optional); Postgres: select 1. Status and duration, never the body or secrets. */
    @PostMapping("/{id}/test")
    public FlowConnectionViews.TestResult test(@PathVariable String id, @RequestBody(required = false) JsonNode body) {
        FlowConnection c = connections.get(id);
        return c.type() == FlowConnection.Type.HTTP
                ? connections.testHttp(c, body == null ? "" : body.path("path").asString(""))
                : connections.testPostgres(c);
    }

    private void record(String type, String id) {
        audit.record(AuditEvent.of(type).withDetail(Map.of("connection_id", id)));
    }
}
