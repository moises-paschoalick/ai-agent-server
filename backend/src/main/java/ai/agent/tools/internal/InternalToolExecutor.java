package ai.agent.tools.internal;

import ai.agent.engine.KnowledgeTools;
import ai.agent.tools.ToolDefinition;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The internal tools that are turned on (by their configuration). The names of every internal tool,
 * on or off, are reserved: no dynamic tool may take them and an assistant function with one of them
 * is a declaration.
 */
public class InternalToolExecutor {

    /** Names of every internal tool this server knows, active or not; the search in knowledge bases runs elsewhere. */
    public static final Set<String> RESERVED = Set.of(GenerateImageTool.NAME, KnowledgeTools.NAME);

    private final Map<String, InternalTool> tools = new LinkedHashMap<>();

    public InternalToolExecutor(List<InternalTool> active) {
        active.stream().sorted(Comparator.comparing(InternalTool::name)).forEach(t -> tools.put(t.name(), t));
    }

    public static InternalToolExecutor none() {
        return new InternalToolExecutor(List.of());
    }

    /** Active tools, ordered by name. */
    public List<ToolDefinition> definitions() {
        return tools.values().stream().map(InternalTool::definition).toList();
    }

    public boolean isInternal(String name) {
        return name != null && tools.containsKey(name);
    }

    public Set<String> reservedNames() {
        return RESERVED;
    }

    public boolean isReserved(String name) {
        return name != null && RESERVED.contains(name);
    }

    public InternalToolResult execute(String name, InternalToolCall call) {
        InternalTool tool = tools.get(name);
        if (tool == null) {
            throw new IllegalArgumentException("Unknown internal tool '" + name + "'");
        }
        return tool.execute(call);
    }
}
