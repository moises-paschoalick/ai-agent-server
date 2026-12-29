package ai.agent.api.v1.dto;

import ai.agent.assistants.Assistant;
import ai.agent.assistants.AssistantTool;
import ai.agent.assistants.FileSearch;
import ai.agent.assistants.McpItem;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** OpenAI "assistant" object; {@code tool_resources} has only the linked knowledge bases (no code_interpreter). */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record AssistantView(
        String id,
        String object,
        long createdAt,
        String name,
        String description,
        String model,
        String instructions,
        List<Object> tools,
        Map<String, Object> toolResources,
        Map<String, String> metadata,
        Double temperature,
        Double topP,
        JsonNode responseFormat,
        // Not in the OpenAI assistant object (only in its runs): the default of this assistant's runs, chat and channels
        boolean parallelToolCalls) {

    /** The functions, file_search and, last, the MCP servers. */
    static List<Object> tools(List<AssistantTool> functions, FileSearch search, List<McpItem> mcp) {
        List<Object> all = new ArrayList<>(functions);
        if (search.enabled()) {
            all.add(search.tool());
        }
        mcp.forEach(m -> all.add(m.tool()));
        return all;
    }

    public static AssistantView of(Assistant a) {
        return new AssistantView(a.id(), "assistant", a.createdAt(), a.name(), a.description(), a.model(),
                a.instructions(), tools(a.tools(), a.fileSearch(), a.mcp()), a.fileSearch().resources(), a.metadata(), a.temperature(), a.topP(), a.responseFormat(), a.parallel());
    }
}
