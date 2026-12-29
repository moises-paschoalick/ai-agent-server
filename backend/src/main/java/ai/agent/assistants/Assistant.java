package ai.agent.assistants;

import lombok.With;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * Reusable configuration for /v1 runs. {@code responseFormat} is kept as sent and ignored.
 */
@With
public record Assistant(
        String id,
        long createdAt,
        String name,
        String description,
        String model,
        String instructions,
        List<AssistantTool> tools,
        Map<String, String> metadata,
        Double temperature,
        Double topP,
        JsonNode responseFormat,
        Boolean parallelToolCalls,
        FileSearch fileSearch,
        List<McpItem> mcp) {

    /** Without {@code parallel_tool_calls}: on, the default. */
    public Assistant(String id, long createdAt, String name, String description, String model, String instructions,
                     List<AssistantTool> tools, Map<String, String> metadata, Double temperature, Double topP,
                     JsonNode responseFormat) {
        this(id, createdAt, name, description, model, instructions, tools, metadata, temperature, topP, responseFormat, null);
    }

    /** Without the search in knowledge bases nor MCP servers. */
    public Assistant(String id, long createdAt, String name, String description, String model, String instructions,
                     List<AssistantTool> tools, Map<String, String> metadata, Double temperature, Double topP,
                     JsonNode responseFormat, Boolean parallelToolCalls) {
        this(id, createdAt, name, description, model, instructions, tools, metadata, temperature, topP, responseFormat,
                parallelToolCalls, null, null);
    }

    /** The model may ask for several tools in one answer; null (not set, or an assistant saved before) is on. */
    public boolean parallel() {
        return !Boolean.FALSE.equals(parallelToolCalls);
    }

    public Assistant {
        tools = tools == null ? List.of() : List.copyOf(tools);
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
        if (responseFormat != null && responseFormat.isNull()) {
            responseFormat = null;
        }
        fileSearch = fileSearch == null ? FileSearch.none() : fileSearch;
        mcp = mcp == null ? List.of() : List.copyOf(mcp);
    }
}
