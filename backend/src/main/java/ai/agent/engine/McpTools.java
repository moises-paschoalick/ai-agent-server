package ai.agent.engine;

import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.List;
import java.util.function.BooleanSupplier;

/** Tools of MCP servers, offered to the model as {@code <label>__<tool>} and called by the server. */
public interface McpTools {

    /** The longest tool name the providers take. */
    int MAX_NAME = 64;

    record Tool(String name, ToolSpecification specification, String serverId, String serverLabel, String tool) {}

    /** {@code errorCode}: null when it worked; {@code text} is for the model either way. */
    record Result(String text, String errorCode) {}

    /** The tools of the selection that can be used now. */
    List<Tool> tools(McpSelection selection);

    /** One call, never repeated; ends soon after {@code cancelled} says so. A failure comes in the result. */
    Result call(Tool tool, String argumentsJson, BooleanSupplier cancelled);

    static String name(String label, String tool) {
        return label + "__" + tool;
    }

    static McpTools none() {
        return new McpTools() {
            @Override
            public List<Tool> tools(McpSelection selection) {
                return List.of();
            }

            @Override
            public Result call(Tool tool, String argumentsJson, BooleanSupplier cancelled) {
                throw new IllegalStateException("There are no MCP servers");
            }
        };
    }
}
