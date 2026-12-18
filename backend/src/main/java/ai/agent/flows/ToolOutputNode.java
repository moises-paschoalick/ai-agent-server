package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/** Ends the execution: the value at {@code path} (default {@code msg.payload}) is the tool result. */
public class ToolOutputNode implements FlowNodeType {

    public static final String DEFAULT_PATH = "msg.payload";

    @Override
    public String type() {
        return FlowGraphValidator.TOOL_OUTPUT;
    }

    @Override
    public int outputs(JsonNode config) {
        return 0;
    }

    @Override
    public boolean supportsErrorPort() {
        return false;
    }

    @Override
    public List<String> validate(JsonNode config) {
        List<String> problems = new ArrayList<>();
        String path = path(config);
        try {
            MsgPath.parseMsg(path, true);
        } catch (IllegalArgumentException e) {
            problems.add("path: " + e.getMessage());
        }
        return problems;
    }

    @Override
    public NodeResult run(ObjectNode msg, JsonNode config, NodeContext ctx) {
        JsonNode value = MsgPath.parseMsg(path(config), true).get(msg);
        return NodeResult.finish(value == null ? JsonNodeFactory.instance.nullNode() : value);
    }

    private static String path(JsonNode config) {
        JsonNode path = config == null ? null : config.get("path");
        return path == null || !path.isString() || path.stringValue().isBlank() ? DEFAULT_PATH : path.stringValue();
    }
}
