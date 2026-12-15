package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Applies, in order, {@code operations}: {@code {"op": "set", "path": "msg.x", "value": ...}} (fixed value or
 * expressions) and {@code {"op": "delete", "path": "msg.y"}}; then goes out through port 0.
 */
public class SetNode implements FlowNodeType {

    @Override
    public String type() {
        return "set";
    }

    @Override
    public List<String> validate(JsonNode config) {
        List<String> problems = new ArrayList<>();
        JsonNode operations = config == null ? null : config.get("operations");
        if (operations == null || !operations.isArray()) {
            problems.add("operations must be a list");
            return problems;
        }
        int i = 0;
        for (JsonNode op : operations.values()) {
            String where = "operations[" + i++ + "]";
            String kind = op.path("op").asString("");
            if (!kind.equals("set") && !kind.equals("delete")) {
                problems.add(where + ".op must be \"set\" or \"delete\"");
                continue;
            }
            try {
                MsgPath.parseMsg(op.path("path").asString(""), false);
            } catch (IllegalArgumentException e) {
                problems.add(where + ".path: " + e.getMessage());
            }
            if (kind.equals("set") && !op.has("value")) {
                problems.add(where + " needs a value");
            }
        }
        return problems;
    }

    @Override
    public NodeResult run(ObjectNode msg, JsonNode config, NodeContext ctx) {
        for (JsonNode op : config.get("operations").values()) {
            MsgPath path = MsgPath.parseMsg(op.get("path").stringValue(), false);
            if (op.get("op").stringValue().equals("set")) {
                // Resolved against msg as it is now: an earlier operation is seen by a later one
                path.set(msg, ctx.expressions().resolve(op.get("value"), msg));
            } else {
                path.remove(msg);
            }
        }
        return NodeResult.to(0, msg);
    }
}
