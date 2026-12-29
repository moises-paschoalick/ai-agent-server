package ai.agent.assistants;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** An {@code mcp} item of the tools: a connected server and which of its tools the assistant may use (null: not sent, none). */
public record McpItem(String serverLabel, String serverId, List<String> allowedTools) {

    public static final String TYPE = "mcp";

    public McpItem {
        allowedTools = allowedTools == null ? null : List.copyOf(allowedTools);
    }

    public List<String> allowed() {
        return allowedTools == null ? List.of() : allowedTools;
    }

    /** The item in the format of the OpenAI list of tools. */
    public Map<String, Object> tool() {
        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("type", TYPE);
        tool.put("server_label", serverLabel);
        tool.put("server_id", serverId);
        if (allowedTools != null) {
            tool.put("allowed_tools", allowedTools);
        }
        return tool;
    }
}
