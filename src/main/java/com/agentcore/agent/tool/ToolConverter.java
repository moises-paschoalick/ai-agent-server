package com.agentcore.agent.tool;

import com.agentcore.entity.ToolDefinition;
import com.agentcore.entity.ToolProperty;

import dev.langchain4j.agent.tool.ToolParameters;
import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ToolConverter {

    public static ToolSpecification toSpecification(ToolDefinition tool) {

        Map<String, ToolProperty> parameters = tool.getParameters().getProperties();

        Map<String, Map<String, Object>> schemaProperties = new HashMap<>();
        List<String> required = tool.getParameters().getRequired();

        for (Map.Entry<String, ToolProperty> entry : parameters.entrySet()) {
            String name = entry.getKey();
            ToolProperty property = entry.getValue();

            schemaProperties.put(name, convertProperty(property));

            if (property.isRequired()) {
                required.add(name);
            }
        }

        ToolParameters toolParameters = ToolParameters.builder()
                .properties(schemaProperties)
                .required(required)
                .build();

        return ToolSpecification.builder()
                .name(tool.getName())
                .description(tool.getDescription())
                .parameters(toolParameters)
                .build();
    }

    private static Map<String, Object> convertProperty(ToolProperty property) {
        Map<String, Object> map = new HashMap<>();
        map.put("type", property.getType());
        map.put("description", property.getDescription());
        return map;
    }
}