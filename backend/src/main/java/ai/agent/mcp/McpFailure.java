package ai.agent.mcp;

/** An MCP server could not be used. The message is for the owner of the server, never for the model. */
public class McpFailure extends RuntimeException {

    public static final String BLOCKED = "mcp_blocked_address";
    public static final String UNAUTHORIZED = "mcp_unauthorized";
    public static final String UNAVAILABLE = "mcp_unavailable";
    public static final String TIMEOUT = "mcp_timeout";
    public static final String TOO_LARGE = "mcp_response_too_large";
    public static final String CANCELLED = "mcp_cancelled";

    private final String code;

    public McpFailure(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
