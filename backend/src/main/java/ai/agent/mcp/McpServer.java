package ai.agent.mcp;

import java.net.URI;
import java.util.List;
import java.util.Locale;

/** An MCP server someone connected. {@code tools}: the list they accepted, the only one the models get. */
public record McpServer(String id, String name, String url, Auth auth, String headerName, String encryptedSecret,
                        List<McpTool> tools, long toolsUpdatedAt, long createdAt, long updatedAt) {

    public enum Auth {
        NONE, BEARER, HEADER;

        public String json() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public McpServer {
        auth = auth == null ? Auth.NONE : auth;
        tools = tools == null ? List.of() : List.copyOf(tools);
    }

    McpServer withTools(List<McpTool> list, long now) {
        return new McpServer(id, name, url, auth, headerName, encryptedSecret, list, now, createdAt, now);
    }

    /** Scheme, host and port: who receives the credential. */
    static String origin(String url) {
        URI uri = URI.create(url);
        int port = uri.getPort() >= 0 ? uri.getPort() : "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
        return (uri.getScheme() + "://" + uri.getHost() + ":" + port).toLowerCase(Locale.ROOT);
    }
}
