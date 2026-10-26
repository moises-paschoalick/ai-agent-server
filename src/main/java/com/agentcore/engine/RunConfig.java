package com.agentcore.engine;

import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.List;

/**
 * What one execution uses: instructions (system message, optional), model value
 * (null = default) and the dynamic tools; system tools are always added by the runner.
 */
public record RunConfig(String instructions, String model, List<ToolSpecification> tools) {

    public RunConfig {
        tools = tools == null ? List.of() : List.copyOf(tools);
    }
}
