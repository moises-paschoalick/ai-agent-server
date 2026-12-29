package ai.agent.mcp;

import ai.agent.errors.ApiException;
import org.springframework.http.HttpStatus;

/** The service offers another list than the one the caller has seen: nothing was saved. */
public class McpToolsChangedException extends ApiException {

    private final transient McpViews.Changes changes;

    McpToolsChangedException(McpViews.Changes changes) {
        super(HttpStatus.CONFLICT, "invalid_request_error", "mcp_tools_changed",
                "The tools of this MCP server changed. Review the changes and send their digest to accept them.");
        this.changes = changes;
    }

    public McpViews.Changes changes() {
        return changes;
    }
}
