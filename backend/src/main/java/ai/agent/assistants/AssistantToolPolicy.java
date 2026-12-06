package ai.agent.assistants;

import ai.agent.engine.InternalToolSelection;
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
 * a function named like an internal tool is a declaration even while that tool is off.
 */
@Component
public class AssistantToolPolicy {

    public enum Mode { ALL, DECLARED }

    /** Client tools for the model, and the system and internal tools the execution may use. */
    public record ExecutionTools(List<ToolSpecification> clientTools, SystemToolSelection systemTools,
                                 InternalToolSelection internalTools) {}

    private final SystemToolExecutor systemTools;
    private final InternalToolExecutor internalTools;
    private final Mode mode;

    @Autowired
    public AssistantToolPolicy(SystemToolExecutor systemTools, InternalToolExecutor internalTools,
                               @Value("${agent.tools.system-mode:all}") String mode) {
        this.systemTools = systemTools;
        this.internalTools = internalTools;
        this.mode = parse(mode);
    }

    /** Without internal tools (tests). */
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

    public ExecutionTools resolve(List<AssistantTool> tools) {
        List<AssistantTool> client = tools.stream()
                .filter(t -> !systemTools.isSystem(t.function().name()) && !internalTools.isReserved(t.function().name()))
                .toList();
        List<String> declared = tools.stream().map(t -> t.function().name()).filter(systemTools::isSystem).toList();
        List<String> declaredInternal = tools.stream().map(t -> t.function().name())
                .filter(internalTools::isInternal).toList();
        return new ExecutionTools(AssistantTool.specifications(client),
                mode == Mode.ALL ? SystemToolSelection.all() : SystemToolSelection.only(declared),
                InternalToolSelection.only(declaredInternal));
    }
}
