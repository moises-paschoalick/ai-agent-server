package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Compares {@code property} with {@code rules}, in order, one output per rule. {@code mode} "first" (default) sends to
 * the first rule that matches; "all" to every one. {@code else} matches when no earlier rule did and must be the
 * last rule. Without a match the path ends, without error. Rule values may be expressions.
 */
public class SwitchNode implements FlowNodeType {

    static final Set<String> OPERATORS = Set.of("eq", "neq", "lt", "lte", "gt", "gte", "between", "in", "contains", "regex",
            "isEmpty", "isNotEmpty", "isType", "else");
    private static final Set<String> NO_VALUE = Set.of("isEmpty", "isNotEmpty", "else");
    private static final Set<String> JSON_TYPES = Set.of("string", "number", "boolean", "array", "object", "null");

    @Override
    public String type() {
        return "switch";
    }

    @Override
    public int outputs(JsonNode config) {
        JsonNode rules = config == null ? null : config.get("rules");
        return rules != null && rules.isArray() ? rules.size() : 0;
    }

    @Override
    public List<String> validate(JsonNode config) {
        List<String> problems = new ArrayList<>();
        if (config == null || !config.isObject()) {
            problems.add("needs property and rules");
            return problems;
        }
        try {
            MsgPath.parseMsg(config.path("property").asString(""), true);
        } catch (IllegalArgumentException e) {
            problems.add("property: " + e.getMessage());
        }
        String mode = config.path("mode").asString("first");
        if (!mode.equals("first") && !mode.equals("all")) {
            problems.add("mode must be \"first\" or \"all\"");
        }
        JsonNode rules = config.get("rules");
        if (rules == null || !rules.isArray() || rules.isEmpty()) {
            problems.add("rules must be a non-empty list");
            return problems;
        }
        for (int i = 0; i < rules.size(); i++) {
            JsonNode rule = rules.get(i);
            String where = "rules[" + i + "]";
            String op = rule.path("op").asString("");
            if (!OPERATORS.contains(op)) {
                problems.add(where + ".op '" + op + "' is unknown; use one of " + String.join(", ", OPERATORS.stream().sorted().toList()));
                continue;
            }
            if (op.equals("else") && i != rules.size() - 1) {
                problems.add(where + ": else must be the last rule");
            }
            if (!NO_VALUE.contains(op) && !rule.has("value")) {
                problems.add(where + " (" + op + ") needs a value");
                continue;
            }
            JsonNode value = rule.get("value");
            boolean expression = value != null && value.isString() && Expressions.has(value.stringValue());
            switch (op) {
                case "between" -> {
                    if (!rule.has("value2")) {
                        problems.add(where + " (between) needs value and value2");
                    }
                }
                case "in" -> {
                    if (!expression && !value.isArray()) {
                        problems.add(where + " (in) value must be a list");
                    }
                }
                case "regex" -> {
                    if (!expression) {
                        try {
                            Pattern.compile(Expressions.asText(value));
                        } catch (PatternSyntaxException e) {
                            problems.add(where + " (regex) is invalid: " + e.getDescription());
                        }
                    }
                }
                case "isType" -> {
                    if (!expression && !JSON_TYPES.contains(Expressions.asText(value))) {
                        problems.add(where + " (isType) value must be one of " + String.join(", ", JSON_TYPES.stream().sorted().toList()));
                    }
                }
                default -> {
                }
            }
        }
        return problems;
    }

    @Override
    public NodeResult run(ObjectNode msg, JsonNode config, NodeContext ctx) {
        JsonNode property = MsgPath.parseMsg(config.path("property").asString(""), true).get(msg);
        boolean all = config.path("mode").asString("first").equals("all");
        JsonNode rules = config.get("rules");
        List<NodeResult.Output> outputs = new ArrayList<>();
        for (int i = 0; i < rules.size(); i++) {
            JsonNode rule = rules.get(i);
            boolean matches = rule.get("op").stringValue().equals("else")
                    ? outputs.isEmpty()
                    : matches(rule, property, msg, ctx);
            if (matches) {
                // Each output gets its own copy; the executor copies again per edge
                outputs.add(new NodeResult.Output(i, outputs.isEmpty() ? msg : msg.deepCopy()));
                if (!all) {
                    break;
                }
            }
        }
        return NodeResult.to(outputs);
    }

    private static boolean matches(JsonNode rule, JsonNode a, ObjectNode msg, NodeContext ctx) {
        String op = rule.get("op").stringValue();
        JsonNode b = rule.has("value") ? ctx.expressions().resolve(rule.get("value"), msg) : null;
        return switch (op) {
            case "eq" -> equal(a, b);
            case "neq" -> !equal(a, b);
            case "lt" -> compare(a, b) instanceof Integer c && c < 0;
            case "lte" -> compare(a, b) instanceof Integer c && c <= 0;
            case "gt" -> compare(a, b) instanceof Integer c && c > 0;
            case "gte" -> compare(a, b) instanceof Integer c && c >= 0;
            case "between" -> {
                JsonNode c = ctx.expressions().resolve(rule.get("value2"), msg);
                yield compare(a, b) instanceof Integer low && low >= 0 && compare(a, c) instanceof Integer high && high <= 0;
            }
            case "in" -> b != null && b.isArray() && b.values().stream().anyMatch(v -> equal(a, v));
            case "contains" -> contains(a, b);
            case "regex" -> a != null && !a.isContainer() && !a.isNull()
                    && Pattern.compile(Expressions.asText(b)).matcher(new DeadlineCharSequence(Expressions.asText(a), ctx.deadline(), ctx.clock())).find();
            case "isEmpty" -> empty(a);
            case "isNotEmpty" -> !empty(a);
            case "isType" -> typeOf(a).equals(Expressions.asText(b));
            default -> false;
        };
    }

    static String typeOf(JsonNode v) {
        if (v == null || v.isNull()) {
            return "null";
        }
        if (v.isString()) {
            return "string";
        }
        if (v.isNumber()) {
            return "number";
        }
        if (v.isBoolean()) {
            return "boolean";
        }
        return v.isArray() ? "array" : "object";
    }

    private static boolean empty(JsonNode v) {
        return v == null || v.isNull() || v.isString() && v.stringValue().isEmpty() || v.isContainer() && v.isEmpty();
    }

    private static BigDecimal number(JsonNode v) {
        if (v == null) {
            return null;
        }
        if (v.isNumber()) {
            return v.decimalValue();
        }
        if (v.isString()) {
            try {
                return new BigDecimal(v.stringValue().strip());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /** Numbers (or numeric text against a number) by value; anything else as equal JSON. */
    static boolean equal(JsonNode a, JsonNode b) {
        if (a == null || b == null) {
            return (a == null || a.isNull()) && (b == null || b.isNull());
        }
        if (a.isNumber() || b.isNumber()) {
            BigDecimal x = number(a);
            BigDecimal y = number(b);
            return x != null && y != null && x.compareTo(y) == 0;
        }
        return a.equals(b);
    }

    /** Null when the two cannot be ordered: numbers by value, texts alphabetically. */
    private static Integer compare(JsonNode a, JsonNode b) {
        if (a == null || b == null) {
            return null;
        }
        if (a.isString() && b.isString()) {
            return Integer.signum(a.stringValue().compareTo(b.stringValue()));
        }
        BigDecimal x = number(a);
        BigDecimal y = number(b);
        return x == null || y == null ? null : x.compareTo(y);
    }

    private static boolean contains(JsonNode a, JsonNode b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.isString()) {
            return a.stringValue().contains(Expressions.asText(b));
        }
        if (a.isArray()) {
            return a.values().stream().anyMatch(v -> equal(v, b));
        }
        return a.isObject() && a.has(Expressions.asText(b));
    }
}
