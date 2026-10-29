package com.agentcore.assistants;

import java.util.Map;

/**
 * A tool of an assistant, as in the OpenAI format; only {@code type = "function"} is kept.
 */
public record AssistantTool(String type, Function function) {

    public record Function(String name, String description, Map<String, Object> parameters, Boolean strict) {}

    public static AssistantTool function(String name, String description, Map<String, Object> parameters, Boolean strict) {
        return new AssistantTool("function", new Function(name, description, parameters, strict));
    }
}
