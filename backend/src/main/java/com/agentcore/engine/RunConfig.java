package com.agentcore.engine;

import com.agentcore.llm.CallOptions;
import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.List;

/**
 * What one execution uses: instructions (system message, optional), model value
 * (null = default), the dynamic tools (system tools are always added by the runner) and
 * call options such as temperature and top_p.
 */
public record RunConfig(String instructions, String model, List<ToolSpecification> tools, CallOptions options) {

    public RunConfig {
        tools = tools == null ? List.of() : List.copyOf(tools);
        options = options == null ? CallOptions.defaults() : options;
    }

    public RunConfig(String instructions, String model, List<ToolSpecification> tools) {
        this(instructions, model, tools, CallOptions.defaults());
    }
}
