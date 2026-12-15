package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code {{msg.path}}} and {@code {{env.NAME}}} in node fields. A field that is only the expression keeps the type
 * of the value; inside a longer text the value becomes text. A missing path is empty (null alone, "" in a text).
 * {@code env} reads only the variables of {@code AGENT_FLOWS_ENV}: the graph validation refuses the others.
 */
public final class Expressions {

    private static final Pattern EXPRESSION = Pattern.compile("\\{\\{(.*?)}}");
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final Set<String> allowedEnv;
    private final Function<String, String> environment;

    public Expressions(Set<String> allowedEnv, Function<String, String> environment) {
        this.allowedEnv = Set.copyOf(allowedEnv);
        this.environment = environment;
    }

    public static Expressions of(FlowSettings settings) {
        return new Expressions(settings.env(), System::getenv);
    }

    public static boolean has(String text) {
        return text != null && text.contains("{{");
    }

    /** Strings inside {@code template} evaluated, objects and lists walked; anything else as it is. */
    public JsonNode resolve(JsonNode template, JsonNode msg) {
        if (template == null) {
            return NODES.nullNode();
        }
        if (template.isString()) {
            return resolve(template.stringValue(), msg);
        }
        if (template.isObject()) {
            ObjectNode out = NODES.objectNode();
            for (Map.Entry<String, JsonNode> e : template.properties()) {
                out.set(e.getKey(), resolve(e.getValue(), msg));
            }
            return out;
        }
        if (template.isArray()) {
            ArrayNode out = NODES.arrayNode();
            template.values().forEach(v -> out.add(resolve(v, msg)));
            return out;
        }
        return template.deepCopy();
    }

    public JsonNode resolve(String text, JsonNode msg) {
        if (!has(text)) {
            return NODES.stringNode(text);
        }
        Matcher whole = EXPRESSION.matcher(text.strip());
        if (whole.matches()) {
            JsonNode value = value(whole.group(1), msg);
            return value == null ? NODES.nullNode() : value.deepCopy();
        }
        return NODES.stringNode(text(text, msg));
    }

    /** Always text: each expression replaced by its value as text (objects and lists as JSON). */
    public String text(String text, JsonNode msg) {
        if (!has(text)) {
            return text;
        }
        Matcher m = EXPRESSION.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement(asText(value(m.group(1), msg))));
        }
        m.appendTail(out);
        return out.toString();
    }

    public static String asText(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return "";
        }
        return value.isString() ? value.stringValue() : value.toString();
    }

    private JsonNode value(String expression, JsonNode msg) {
        MsgPath path = MsgPath.parse(expression);
        if (path.root().equals("msg")) {
            return path.get(msg);
        }
        String name = (String) path.segments().getFirst();
        if (!allowedEnv.contains(name)) {
            throw new NodeFailure("environment variable " + name + " is not in AGENT_FLOWS_ENV");
        }
        String value = environment.apply(name);
        return value == null ? null : NODES.stringNode(value);
    }

    /** The problems of every expression in the strings of {@code config}, each prefixed with where it is. */
    public List<String> problems(JsonNode config) {
        List<String> problems = new ArrayList<>();
        collect(config, problems);
        return problems;
    }

    private void collect(JsonNode node, List<String> problems) {
        if (node == null) {
            return;
        }
        if (node.isString()) {
            problems.addAll(problems(node.stringValue()));
        } else if (node.isContainer()) {
            node.values().forEach(v -> collect(v, problems));
        }
    }

    public List<String> problems(String text) {
        if (!has(text)) {
            return List.of();
        }
        List<String> problems = new ArrayList<>();
        Matcher m = EXPRESSION.matcher(text);
        StringBuilder rest = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(rest, "");
            String problem = problem(m.group(1));
            if (problem != null) {
                problems.add(problem);
            }
        }
        m.appendTail(rest);
        if (rest.indexOf("{{") >= 0) {
            problems.add("unclosed expression in '" + text + "'");
        }
        return problems;
    }

    private String problem(String expression) {
        MsgPath path;
        try {
            path = MsgPath.parse(expression);
        } catch (IllegalArgumentException e) {
            return "invalid expression {{" + expression + "}}: " + e.getMessage();
        }
        if (path.root().equals("msg")) {
            return null;
        }
        if (!path.root().equals("env")) {
            return "expression {{" + expression + "}} must start with msg or env";
        }
        if (path.segments().size() != 1 || !(path.segments().getFirst() instanceof String name)) {
            return "expression {{" + expression + "}} must be env.NAME";
        }
        if (!allowedEnv.contains(name)) {
            return "environment variable " + name + " is not in AGENT_FLOWS_ENV";
        }
        return null;
    }
}
