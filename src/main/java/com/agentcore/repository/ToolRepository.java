package com.agentcore.repository;


import com.agentcore.entity.ToolDefinition;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.List;

@Repository
public class ToolRepository {

    private final ObjectMapper mapper = new ObjectMapper();

    public List<ToolDefinition> loadTools() {

        try {
            InputStream is = getClass()
                    .getClassLoader()
                    .getResourceAsStream("tools.json");

            if(is == null) {
                throw new RuntimeException("tools.json not found in classpath");
            }


            return mapper.readValue(
                    is,
                    new TypeReference<List<ToolDefinition>>() {}
            );

        } catch (Exception e) {
            throw new RuntimeException("Failed to load tools", e);
        }

    }
}
