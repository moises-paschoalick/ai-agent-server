package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Checks tool arguments against the trigger's JSON Schema: type, required, properties, items and enum, the parts
 * the catalog validates. Other keywords are not checked.
 */
final class ArgumentValidator {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private ArgumentValidator() {
    }

    static List<String> problems(Map<String, Object> schema, JsonNode arguments) {
        List<String> problems = new ArrayList<>();
        check(JSON.valueToTree(schema == null ? Map.of("type", "object") : schema), arguments, "arguments", problems);
        return problems;
    }

    private static void check(JsonNode schema, JsonNode value, String where, List<String> problems) {
        JsonNode type = schema.get("type");
        if (type != null && !typeMatches(type, value)) {
            problems.add(where + " must be " + (type.isArray() ? "one of " + type : type.asString()) + ", got " + SwitchNode.typeOf(value));
            return;
        }
        JsonNode enumValues = schema.get("enum");
        if (enumValues != null && enumValues.isArray() && enumValues.values().stream().noneMatch(v -> v.equals(value))) {
            problems.add(where + " must be one of " + enumValues);
        }
        if (value != null && value.isObject()) {
            JsonNode required = schema.get("required");
            if (required != null && required.isArray()) {
                for (JsonNode name : required.values()) {
                    if (!value.has(name.asString())) {
                        problems.add("missing required argument '" + (where.equals("arguments") ? "" : where.substring(10) + ".") + name.asString() + "'");
                    }
                }
            }
            JsonNode properties = schema.get("properties");
            if (properties != null && properties.isObject()) {
                for (Map.Entry<String, JsonNode> p : properties.properties()) {
                    if (value.has(p.getKey()) && p.getValue().isObject()) {
                        check(p.getValue(), value.get(p.getKey()), where + "." + p.getKey(), problems);
                    }
                }
            }
        }
        JsonNode items = schema.get("items");
        if (value != null && value.isArray() && items != null && items.isObject()) {
            for (int i = 0; i < value.size(); i++) {
                check(items, value.get(i), where + "[" + i + "]", problems);
            }
        }
    }

    private static boolean typeMatches(JsonNode type, JsonNode value) {
        if (type.isArray()) {
            return type.values().stream().anyMatch(t -> typeMatches(t, value));
        }
        String t = type.asString();
        String actual = SwitchNode.typeOf(value);
        return switch (t) {
            case "integer" -> value != null && value.isNumber() && (value.isIntegralNumber() || value.decimalValue().stripTrailingZeros().scale() <= 0);
            case "number" -> actual.equals("number");
            default -> actual.equals(t);
        };
    }
}
