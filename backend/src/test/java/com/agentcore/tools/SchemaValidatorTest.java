package com.agentcore.tools;

import com.agentcore.errors.ValidationException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SchemaValidatorTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> schema(String json) {
        return new ObjectMapper().readValue(json, Map.class);
    }

    private static void rejects(String json, String messagePart) {
        assertThatThrownBy(() -> SchemaValidator.validateParameters(schema(json)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining(messagePart);
    }

    @Test
    void acceptsEnumNestedArraysNullableAndUnknownKeywords() {
        assertThatCode(() -> SchemaValidator.validateParameters(schema("""
                {"type":"object","properties":{
                  "unit":{"type":"string","enum":["c","f"]},
                  "when":{"type":"string","format":"date-time"},
                  "status":{"type":["string","null"],"enum":["a",null]},
                  "tags":{"type":"array","items":{"type":"object","properties":{"k":{"type":"string"}},"required":["k"]}},
                  "choice":{"anyOf":[{"type":"string"},{"type":"integer"}]}},
                 "required":["unit"]}"""))).doesNotThrowAnyException();
    }

    @Test
    void rootMustBeAnObject() {
        rejects("{\"type\":\"string\"}", "root type");
    }

    @Test
    void unknownTypeCitesThePath() {
        rejects("{\"type\":\"object\",\"properties\":{\"when\":{\"type\":\"date\"}}}", "parameters.properties.when.type");
    }

    @Test
    void propertiesMustBeAnObject() {
        rejects("{\"type\":\"object\",\"properties\":[]}", "parameters.properties");
    }

    @Test
    void enumMustBeANonEmptyList() {
        rejects("{\"type\":\"object\",\"properties\":{\"u\":{\"type\":\"string\",\"enum\":[]}}}", "enum");
    }

    @Test
    void requiredMustReferenceExistingProperties() {
        rejects("{\"type\":\"object\",\"properties\":{},\"required\":[\"city\"]}", "missing property 'city'");
    }

    @Test
    void nestedProblemsAreFound() {
        rejects("{\"type\":\"object\",\"properties\":{\"tags\":{\"type\":\"array\",\"items\":{\"type\":\"object\",\"required\":[\"x\"]}}}}",
                "parameters.properties.tags.items.required");
    }

    @Test
    void namesFollowTheProviderRule() {
        assertThatCode(() -> SchemaValidator.validateName("get_weather-2")).doesNotThrowAnyException();
        assertThatThrownBy(() -> SchemaValidator.validateName("get weather!")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> SchemaValidator.validateName("")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> SchemaValidator.validateName("x".repeat(65))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> SchemaValidator.validateName(null)).isInstanceOf(ValidationException.class);
    }
}
