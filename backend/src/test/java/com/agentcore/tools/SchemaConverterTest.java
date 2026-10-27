package com.agentcore.tools;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonAnyOfSchema;
import dev.langchain4j.model.chat.request.json.JsonArraySchema;
import dev.langchain4j.model.chat.request.json.JsonEnumSchema;
import dev.langchain4j.model.chat.request.json.JsonNullSchema;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonRawSchema;
import dev.langchain4j.model.chat.request.json.JsonStringSchema;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SchemaConverterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ToolDefinition seed(String name) throws Exception {
        try (InputStream is = SchemaConverterTest.class.getClassLoader().getResourceAsStream("tools.json")) {
            return MAPPER.readValue(is, new TypeReference<List<ToolDefinition>>() {}).stream()
                    .filter(t -> t.name().equals(name)).findFirst().orElseThrow();
        }
    }

    @SuppressWarnings("unchecked")
    private static ToolDefinition tool(String parametersJson) {
        return new ToolDefinition("t", "d", MAPPER.readValue(parametersJson, Map.class), false);
    }

    @Test
    void weatherKeepsEnumRequiredAndDescriptions() throws Exception {
        ToolSpecification spec = SchemaConverter.toSpecification(seed("get_weather"));
        JsonObjectSchema params = spec.parameters();

        assertThat(spec.name()).isEqualTo("get_weather");
        assertThat(params.required()).containsExactly("city");
        assertThat(((JsonStringSchema) params.properties().get("city")).description()).isEqualTo("City name, e.g. Campinas");
        JsonEnumSchema unit = (JsonEnumSchema) params.properties().get("unit");
        assertThat(unit.enumValues()).containsExactly("celsius", "fahrenheit");
        assertThat(unit.description()).isEqualTo("Temperature unit");
    }

    @Test
    void orderStatusHasItsRequiredId() throws Exception {
        assertThat(SchemaConverter.toSpecification(seed("get_order_status")).parameters().required())
                .containsExactly("order_id");
    }

    @Test
    void listOrdersStatusIsEnumOrNull() throws Exception {
        JsonObjectSchema params = SchemaConverter.toSpecification(seed("list_orders")).parameters();

        assertThat(params.required()).containsExactly("start_time", "end_time");
        JsonAnyOfSchema status = (JsonAnyOfSchema) params.properties().get("status");
        assertThat(status.description()).isEqualTo("Order status filter; null returns every status");
        assertThat(status.anyOf()).hasSize(2);
        assertThat(((JsonEnumSchema) status.anyOf().get(0)).enumValues())
                .containsExactly("pending", "shipped", "delivered", "cancelled");
        assertThat(status.anyOf().get(1)).isInstanceOf(JsonNullSchema.class);
    }

    @Test
    void nestedObjectsAndArraysOfObjects() {
        JsonObjectSchema params = SchemaConverter.toSpecification(tool("""
                {"type":"object","properties":{
                  "filter":{"type":"object","description":"f","properties":{"from":{"type":"string"}},"required":["from"],"additionalProperties":false},
                  "tags":{"type":"array","description":"t","items":{"type":"object","properties":{"k":{"type":"string","description":"key"}}}}}}
                """)).parameters();

        JsonObjectSchema filter = (JsonObjectSchema) params.properties().get("filter");
        assertThat(filter.description()).isEqualTo("f");
        assertThat(filter.required()).containsExactly("from");
        assertThat(filter.additionalProperties()).isFalse();

        JsonArraySchema tags = (JsonArraySchema) params.properties().get("tags");
        JsonObjectSchema item = (JsonObjectSchema) tags.items();
        assertThat(((JsonStringSchema) item.properties().get("k")).description()).isEqualTo("key");
    }

    @Test
    void missingRequiredDoesNotFail() {
        assertThat(SchemaConverter.toSpecification(tool("{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"string\"}}}"))
                .parameters().required()).isEmpty();
    }

    @Test
    void unsupportedConstructsAreSentRaw() {
        JsonObjectSchema params = SchemaConverter.toSpecification(tool(
                "{\"type\":\"object\",\"properties\":{\"r\":{\"$ref\":\"#/$defs/x\"}}}")).parameters();
        assertThat(params.properties().get("r")).isInstanceOf(JsonRawSchema.class);
        assertThat(((JsonRawSchema) params.properties().get("r")).schema()).contains("#/$defs/x");
    }
}
