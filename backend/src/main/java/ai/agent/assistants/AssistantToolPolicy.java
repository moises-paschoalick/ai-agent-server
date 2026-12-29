package ai.agent.assistants;

import ai.agent.engine.FlowToolSelection;
import ai.agent.engine.FlowTools;
import ai.agent.engine.InternalToolSelection;
import ai.agent.engine.KnowledgeSelection;
import ai.agent.engine.McpSelection;
import ai.agent.engine.SystemToolSelection;
import ai.agent.tools.SystemToolExecutor;
import ai.agent.tools.internal.InternalToolExecutor;
import dev.langchain4j.agent.tool.ToolSpecification;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Tools of an execution with an assistant (a /v1 run or a /chat with assistant_id). A function
 * tool named like a system tool is a declaration of that system tool: it never becomes a client
 * tool. With agent.tools.system-mode=all every system tool is offered; with "declared", only the
 * declared ones. Internal tools (they cost money) are offered only when declared, whatever the mode;
 * a function named like an internal tool is a declaration even while that tool is off. A function named
 * like a published flow is a declaration of that flow: the flow runs on the server, with its own schema.
 * The search in knowledge bases comes from file_search and the linked bases, never from a function, and the tools of MCP servers from the mcp items.
 */
@Component
public class AssistantToolPolicy {

    public enum Mode { ALL, DECLARED }

    /** Client tools for the model, and the system and internal tools the execution may use. */
    public record ExecutionTools(List<ToolSpecification> clientTools, SystemToolSelection systemTools,
                                 InternalToolSelection internalTools, FlowToolSelection flowTools,
                                 KnowledgeSelection knowledge, McpSelection mcp) {}

    private final SystemToolExecutor systemTools;
    private final InternalToolExecutor internalTools;
    private final FlowTools flowTools;
    private final Mode mode;

    @Autowired
    public AssistantToolPolicy(SystemToolExecutor systemTools, InternalToolExecutor internalTools, FlowTools flowTools,
                               @Value("${agent.tools.system-mode:all}") String mode) {
        this.systemTools = systemTools;
        this.internalTools = internalTools;
        this.flowTools = flowTools;
        this.mode = parse(mode);
    }

    /** Without flows (tests). */
    public AssistantToolPolicy(SystemToolExecutor systemTools, InternalToolExecutor internalTools, String mode) {
        this(systemTools, internalTools, FlowTools.none(), mode);
    }

    /** Without internal tools nor flows (tests). */
    public AssistantToolPolicy(SystemToolExecutor systemTools, String mode) {
        this(systemTools, InternalToolExecutor.none(), mode);
    }

    static Mode parse(String value) {
        try {
            return Mode.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            throw new IllegalStateException("agent.tools.system-mode (AGENT_SYSTEM_TOOLS_MODE) must be 'all' or 'declared', got '"
                    + value + "'");
        }
    }

    public Mode mode() {
        return mode;
    }

    /** Without knowledge bases nor MCP servers (tests). */
    public ExecutionTools resolve(List<AssistantTool> tools) {
        return resolve(tools, FileSearch.none(), List.of());
    }

    public ExecutionTools resolve(List<AssistantTool> tools, FileSearch search, List<McpItem> mcp) {
        List<AssistantTool> client = tools.stream()
                .filter(t -> !systemTools.isSystem(t.function().name()) && !internalTools.isReserved(t.function().name()))
                .filter(t -> !flowTools.isFlow(t.function().name()))
                // A flow not published (a new draft, or unpublished) is left out: as a client tool the run would wait for nobody
                .filter(t -> !flowTools.isDraftFlow(t.function().name()))
                .toList();
        List<String> declaredFlows = tools.stream().map(t -> t.function().name())
                .filter(n -> !systemTools.isSystem(n) && !internalTools.isReserved(n))
                .filter(flowTools::isFlow).toList();
        List<String> declared = tools.stream().map(t -> t.function().name()).filter(systemTools::isSystem).toList();
        List<String> declaredInternal = tools.stream().map(t -> t.function().name())
                .filter(internalTools::isInternal).toList();
        return new ExecutionTools(AssistantTool.specifications(client),
                mode == Mode.ALL ? SystemToolSelection.all() : SystemToolSelection.only(declared),
                InternalToolSelection.only(declaredInternal), FlowToolSelection.only(declaredFlows), knowledge(search),
                new McpSelection(mcp.stream().map(m -> new McpSelection.Server(m.serverLabel(), m.serverId(), m.allowed())).toList()));
    }

    private static KnowledgeSelection knowledge(FileSearch search) {
        if (!search.enabled() || search.baseIds().isEmpty()) {
            return KnowledgeSelection.none();
        }
        return new KnowledgeSelection(search.baseIds(),
                search.maxNumResults() == null ? FileSearch.DEFAULT_RESULTS : search.maxNumResults(),
                search.scoreThreshold() == null ? 0 : search.scoreThreshold());
    }
}
