package ai.agent.mcp;

import ai.agent.api.v1.dto.DeletedResponse;
import ai.agent.api.v1.dto.ListResponse;
import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** The MCP servers the assistants may use. The credential goes in, never out. Off (404) with AGENT_MCP_ENABLED=false. */
@RestController
@RequestMapping("/mcp-servers")
@ConditionalOnProperty(name = "agent.mcp.enabled", havingValue = "true", matchIfMissing = true)
public class McpServerController {

    private final McpServerService servers;
    private final AuditLog audit;

    public McpServerController(McpServerService servers, AuditLog audit) {
        this.servers = servers;
        this.audit = audit;
    }

    @GetMapping
    public ListResponse<McpViews.View> list() {
        return new ListResponse<>("list", servers.list().stream().map(this::view).toList(), null, null, false);
    }

    /** Connects and reads the tools; saves only when that works. */
    @PostMapping
    public McpViews.View create(@RequestBody(required = false) McpViews.Request body) {
        McpServer server = servers.create(body);
        record("mcp_server_created", server.id());
        return view(server);
    }

    @GetMapping("/{id}")
    public McpViews.View get(@PathVariable String id) {
        return view(servers.get(id));
    }

    @PutMapping("/{id}")
    public McpViews.View update(@PathVariable String id, @RequestBody(required = false) McpViews.Request body) {
        McpServer server = servers.update(id, body);
        record("mcp_server_updated", id);
        return view(server);
    }

    @DeleteMapping("/{id}")
    public DeletedResponse delete(@PathVariable String id) {
        servers.delete(id);
        record("mcp_server_deleted", id);
        return new DeletedResponse(id, "mcp_server", true);
    }

    /** What the service offers now against the stored list, without saving. */
    @PostMapping("/{id}/check")
    public McpViews.Changes check(@PathVariable String id) {
        return servers.check(id);
    }

    /** Accepts the changes a check has shown. */
    @PostMapping("/{id}/refresh")
    public McpViews.View refresh(@PathVariable String id, @RequestBody(required = false) McpViews.RefreshRequest body) {
        McpServer server = servers.refresh(id, body == null ? null : body.digest());
        record("mcp_server_tools_updated", id);
        return view(server);
    }

    /** The usual error, with the changes to review. */
    @ExceptionHandler(McpToolsChangedException.class)
    public ResponseEntity<Map<String, Object>> changed(McpToolsChangedException e) {
        return ResponseEntity.status(e.getStatus()).body(Map.of("error",
                Map.of("message", e.getMessage(), "code", e.getCode(), "changes", e.changes())));
    }

    private McpViews.View view(McpServer server) {
        return McpViews.View.of(server, servers.users(server.id()));
    }

    private void record(String type, String id) {
        audit.record(AuditEvent.of(type).withDetail(Map.of("server_id", id)));
    }
}
