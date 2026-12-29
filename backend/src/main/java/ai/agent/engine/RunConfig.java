package ai.agent.engine;

import ai.agent.llm.CallOptions;
import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.List;

/**
 * What one execution uses: instructions (system message, optional), model value
 * (null = default), the client tools, call options such as temperature and top_p, the system
 * tools the runner may add (all of them unless said otherwise), the internal tools it may add
 * (none unless said otherwise, since they cost money), the flow tools (none unless declared), the knowledge
 * bases to search and the tools of MCP servers (none unless the assistant has them).
 */
public record RunConfig(String instructions, String model, List<ToolSpecification> tools, CallOptions options,
                        SystemToolSelection systemTools, InternalToolSelection internalTools, FlowToolSelection flowTools,
                        KnowledgeSelection knowledge, McpSelection mcp) {

    public RunConfig {
        tools = tools == null ? List.of() : List.copyOf(tools);
        options = options == null ? CallOptions.defaults() : options;
        systemTools = systemTools == null ? SystemToolSelection.all() : systemTools;
        internalTools = internalTools == null ? InternalToolSelection.none() : internalTools;
        flowTools = flowTools == null ? FlowToolSelection.none() : flowTools;
        knowledge = knowledge == null ? KnowledgeSelection.none() : knowledge;
        mcp = mcp == null ? McpSelection.none() : mcp;
    }

    public RunConfig(String instructions, String model, List<ToolSpecification> tools, CallOptions options,
                     SystemToolSelection systemTools, InternalToolSelection internalTools, FlowToolSelection flowTools) {
        this(instructions, model, tools, options, systemTools, internalTools, flowTools, KnowledgeSelection.none(), McpSelection.none());
    }

    public RunConfig(String instructions, String model, List<ToolSpecification> tools, CallOptions options,
                     SystemToolSelection systemTools, InternalToolSelection internalTools) {
        this(instructions, model, tools, options, systemTools, internalTools, FlowToolSelection.none());
    }

    public RunConfig(String instructions, String model, List<ToolSpecification> tools, CallOptions options,
                     SystemToolSelection systemTools) {
        this(instructions, model, tools, options, systemTools, InternalToolSelection.none());
    }

    public RunConfig(String instructions, String model, List<ToolSpecification> tools, CallOptions options) {
        this(instructions, model, tools, options, SystemToolSelection.all());
    }

    public RunConfig(String instructions, String model, List<ToolSpecification> tools) {
        this(instructions, model, tools, CallOptions.defaults());
    }
}
