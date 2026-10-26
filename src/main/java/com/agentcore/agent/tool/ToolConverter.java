package com.agentcore.agent.tool;

import com.agentcore.entity.ToolDefinition;
import com.agentcore.entity.ToolProperty;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ToolConverter {

    public static ToolSpecification toSpecification(ToolDefinition tool) {

        Map<String, ToolProperty> parameters = tool.getParameters().getProperties();

        JsonObjectSchema.Builder schema = JsonObjectSchema.builder();
        List<String> required = new ArrayList<>(tool.getParameters().getRequired());

        for (Map.Entry<String, ToolProperty> entry : parameters.entrySet()) {
            String name = entry.getKey();
            ToolProperty property = entry.getValue();

            schema.addProperty(name, convertProperty(property));

            if (property.isRequired()) {
                required.add(name);
            }
        }

        return ToolSpecification.builder()
                .name(tool.getName())
                .description(tool.getDescription())
                .parameters(schema.required(required).build())
                .build();
    }

    private static JsonSchemaElement convertProperty(ToolProperty property) {
        String description = property.getDescription();
        return switch (property.getType()) {
            case "integer" -> JsonIntegerSchema.builder().description(description).build();
            case "number"  -> JsonNumberSchema.builder().description(description).build();
            case "boolean" -> JsonBooleanSchema.builder().description(description).build();
            default        -> JsonStringSchema.builder().description(description).build();
        };
    }
}