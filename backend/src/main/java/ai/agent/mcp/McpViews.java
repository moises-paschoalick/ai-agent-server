package ai.agent.mcp;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.List;
import java.util.Map;

/** JSON of /mcp-servers. The secret has no field here, only whether it is set. */
public final class McpViews {

    private McpViews() {
    }

    /**
     * Body of POST and PUT. A secret left out keeps the stored one. {@code digest}: of the changes to the tools that the
     * caller has seen and accepts, when another address or credential brings another list.
     */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Request(String name, String url, AuthRequest auth, String digest) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record AuthRequest(String type, String headerName, String secret) {

        @Override
        public String toString() {
            return "AuthRequest[" + type + "]";
        }
    }

    public record RefreshRequest(String digest) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record View(String id, String object, String name, String url, AuthView auth, List<ToolView> tools, long toolsUpdatedAt,
                       List<User> assistants, long createdAt, long updatedAt) {

        static View of(McpServer s, List<User> assistants) {
            return new View(s.id(), "mcp_server", s.name(), s.url(), new AuthView(s.auth().json(), s.headerName(), s.encryptedSecret() != null),
                    s.tools().stream().map(ToolView::of).toList(), s.toolsUpdatedAt(), assistants, s.createdAt(), s.updatedAt());
        }
    }

    /** An assistant that uses the server. */
    public record User(String id, String name) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AuthView(String type, String headerName, boolean secretSet) {}

    /** {@code reason}: why it is not available. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ToolView(String name, String description, Map<String, Object> parameters, boolean readOnly, boolean available,
                           String reason) {

        static ToolView of(McpTool t) {
            return new ToolView(t.name(), t.description(), t.parameters(), t.readOnly(), t.available(), t.problem());
        }
    }

    /** What the service offers now against the stored list. {@code digest} identifies the new list. */
    public record Changes(String digest, List<ToolView> added, List<Change> changed, List<ToolView> removed) {

        boolean none() {
            return added.isEmpty() && changed.isEmpty() && removed.isEmpty();
        }
    }

    public record Change(String name, ToolView before, ToolView after) {}
}
