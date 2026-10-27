package com.agentcore.tools;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

class ToolDefinitionJsonTest {

    static final String COMPLEX = """
            {"name":"search","description":"d","parameters":{"type":"object","properties":{\
            "unit":{"type":"string","enum":["c","f"]},\
            "filter":{"type":"object","properties":{"from":{"type":"string","format":"date-time"}},"required":["from"]},\
            "tags":{"type":"array","items":{"type":"object","properties":{"k":{"type":"string"}}}},\
            "status":{"type":["string","null"],"description":"optional"}},\
            "required":["unit"]},"strict":true}""";

    @Test
    void roundTripKeepsTheSchemaUnchanged() {
        ObjectMapper mapper = new ObjectMapper();
        ToolDefinition tool = mapper.readValue(COMPLEX, ToolDefinition.class);

        assertThat(mapper.readTree(mapper.writeValueAsString(tool))).isEqualTo(mapper.readTree(COMPLEX));
        assertThat(tool.parameters().keySet()).containsExactly("type", "properties", "required");
    }

    @Test
    void kindIsSerializedInLowerCase() {
        assertThat(new ObjectMapper().writeValueAsString(ToolKind.SYSTEM)).isEqualTo("\"system\"");
    }
}
