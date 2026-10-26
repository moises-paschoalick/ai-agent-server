package com.agentcore.support;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Checks /v1 responses against the fixtures in {@code src/test/resources/contract/}.
 * <p>
 * A fixture is a sample of the object whose values are type markers: {@code string}, {@code integer},
 * {@code number}, {@code boolean}, {@code null}, {@code map} (object of strings), {@code object}, {@code array},
 * {@code any}, {@code json-string} (a string holding a JSON object), {@code call-id}, {@code id:<prefix>},
 * {@code const:<value>} and {@code ref:<fixture>}; alternatives are joined with {@code |}. A nested object is
 * matched field by field (same keys, no extra), an array with one element applies it to every item, and
 * {@code []} requires an empty array. {@code "$extends": "<fixture>"} starts from another fixture and
 * overrides its fields.
 */
public final class ContractValidator {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern CALL_ID = Pattern.compile("^call_[A-Za-z0-9_-]+$");
    private static final List<String> SIMPLE = List.of(
            "string", "integer", "number", "boolean", "null", "map", "object", "array", "any", "json-string", "call-id");

    private ContractValidator() {
    }

    /** Fails with every mismatch between {@code json} and the fixture {@code name}. */
    public static void assertMatches(String name, String json) {
        report(name, errors(fixture(name), JSON.readTree(json), "$", Map.of()));
    }

    /** Checks a /v1 list whose items follow {@code itemFixture}, and that first_id/last_id are the edge items. */
    public static void assertList(String itemFixture, String json) {
        JsonNode actual = JSON.readTree(json);
        List<String> errors = errors(fixture("list"), actual, "$", Map.of("$item", itemFixture));
        JsonNode data = actual.get("data");
        if (data != null && data.isArray()) {
            String first = data.isEmpty() ? null : data.get(0).path("id").asString(null);
            String last = data.isEmpty() ? null : data.get(data.size() - 1).path("id").asString(null);
            checkEdge(errors, "first_id", first, actual.get("first_id"));
            checkEdge(errors, "last_id", last, actual.get("last_id"));
        }
        report("list of " + itemFixture, errors);
    }

    /** Lists problems in the fixture itself: unknown markers or missing references. */
    public static List<String> fixtureProblems(String name) {
        List<String> problems = new ArrayList<>();
        walkFixture(fixture(name), "$", problems);
        return problems;
    }

    public static List<String> errors(JsonNode spec, JsonNode actual, String path, Map<String, String> vars) {
        List<String> errors = new ArrayList<>();
        match(resolve(spec), actual, path, vars, errors);
        return errors;
    }

    static JsonNode fixture(String name) {
        try (InputStream in = ContractValidator.class.getResourceAsStream("/contract/" + name + ".json")) {
            if (in == null) {
                throw new IllegalArgumentException("No contract fixture '" + name + "'");
            }
            return resolve(JSON.readTree(in));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonNode resolve(JsonNode spec) {
        if (!spec.isObject() || !spec.has("$extends")) {
            return spec;
        }
        ObjectNode merged = ((ObjectNode) fixture(spec.get("$extends").asString())).deepCopy();
        spec.properties().forEach(e -> {
            if (!e.getKey().equals("$extends")) {
                merged.set(e.getKey(), e.getValue());
            }
        });
        return merged;
    }

    private static void match(JsonNode spec, JsonNode actual, String path, Map<String, String> vars, List<String> errors) {
        if (spec.isObject()) {
            if (actual == null || !actual.isObject()) {
                errors.add(path + ": expected object, got " + type(actual));
                return;
            }
            spec.properties().forEach(e -> {
                JsonNode value = actual.get(e.getKey());
                if (value == null) {
                    errors.add(path + "." + e.getKey() + ": missing");
                } else {
                    match(resolve(e.getValue()), value, path + "." + e.getKey(), vars, errors);
                }
            });
            actual.properties().forEach(e -> {
                if (!spec.has(e.getKey())) {
                    errors.add(path + "." + e.getKey() + ": unexpected field");
                }
            });
        } else if (spec.isArray()) {
            if (actual == null || !actual.isArray()) {
                errors.add(path + ": expected array, got " + type(actual));
            } else if (spec.isEmpty()) {
                if (!actual.isEmpty()) {
                    errors.add(path + ": expected empty array, got " + actual.size() + " items");
                }
            } else {
                for (int i = 0; i < actual.size(); i++) {
                    match(resolve(spec.get(0)), actual.get(i), path + "[" + i + "]", vars, errors);
                }
            }
        } else {
            List<String> alternativeErrors = new ArrayList<>();
            for (String marker : spec.asString().split("\\|")) {
                List<String> attempt = new ArrayList<>();
                matchMarker(marker, actual, path, vars, attempt);
                if (attempt.isEmpty()) {
                    return;
                }
                alternativeErrors.addAll(attempt);
            }
            errors.add(alternativeErrors.size() == 1 ? alternativeErrors.getFirst()
                    : path + ": expected " + spec.asString() + ", got " + describe(actual));
        }
    }

    private static void matchMarker(String marker, JsonNode actual, String path, Map<String, String> vars, List<String> errors) {
        if (marker.startsWith("ref:")) {
            String name = marker.substring(4);
            match(fixture(vars.getOrDefault(name, name)), actual, path, vars, errors);
            return;
        }
        boolean ok = switch (marker) {
            case "string" -> actual.isString();
            case "integer" -> actual.isIntegralNumber();
            case "number" -> actual.isNumber();
            case "boolean" -> actual.isBoolean();
            case "null" -> actual.isNull();
            case "object" -> actual.isObject();
            case "array" -> actual.isArray();
            case "any" -> true;
            case "map" -> actual.isObject() && actual.properties().stream().allMatch(e -> e.getValue().isString());
            case "json-string" -> actual.isString() && isJsonObject(actual.asString());
            case "call-id" -> actual.isString() && CALL_ID.matcher(actual.asString()).matches();
            default -> {
                if (marker.startsWith("id:")) {
                    yield actual.isString() && actual.asString().matches("^" + Pattern.quote(marker.substring(3)) + "_[A-Za-z0-9]{24}$");
                }
                if (marker.startsWith("const:")) {
                    yield actual.isString() && actual.asString().equals(marker.substring(6));
                }
                throw new IllegalArgumentException("Unknown contract marker '" + marker + "' at " + path);
            }
        };
        if (!ok) {
            errors.add(path + ": expected " + marker + ", got " + describe(actual));
        }
    }

    private static void walkFixture(JsonNode spec, String path, List<String> problems) {
        if (spec.isObject()) {
            spec.properties().forEach(e -> walkFixture(resolve(e.getValue()), path + "." + e.getKey(), problems));
        } else if (spec.isArray()) {
            if (spec.size() > 1) {
                problems.add(path + ": an array fixture holds at most one element");
            }
            spec.forEach(item -> walkFixture(resolve(item), path + "[]", problems));
        } else if (!spec.isString()) {
            problems.add(path + ": markers must be strings, got " + type(spec));
        } else {
            for (String marker : spec.asString().split("\\|")) {
                boolean known = SIMPLE.contains(marker) || marker.startsWith("id:") || marker.startsWith("const:")
                        || marker.equals("ref:$item")
                        || (marker.startsWith("ref:") && ContractValidator.class.getResource("/contract/" + marker.substring(4) + ".json") != null);
                if (!known) {
                    problems.add(path + ": unknown marker '" + marker + "'");
                }
            }
        }
    }

    private static boolean isJsonObject(String text) {
        try {
            return JSON.readTree(text).isObject();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void checkEdge(List<String> errors, String field, String expected, JsonNode actual) {
        String value = actual == null || actual.isNull() ? null : actual.asString();
        if (expected == null ? value != null : !expected.equals(value)) {
            errors.add("$." + field + ": expected " + expected + ", got " + value);
        }
    }

    private static void report(String name, List<String> errors) {
        if (!errors.isEmpty()) {
            throw new AssertionError("Response does not match contract '" + name + "':\n  " + String.join("\n  ", errors));
        }
    }

    private static String type(JsonNode node) {
        return node == null ? "nothing" : node.getNodeType().name().toLowerCase();
    }

    private static String describe(JsonNode node) {
        if (node == null) {
            return "nothing";
        }
        String text = node.toString();
        return type(node) + " " + (text.length() > 60 ? text.substring(0, 60) + "..." : text);
    }
}
