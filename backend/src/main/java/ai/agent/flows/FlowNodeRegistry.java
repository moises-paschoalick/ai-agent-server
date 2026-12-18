package ai.agent.flows;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The node types by name. The trigger ({@value FlowGraph#TRIGGER}) is not here: it lives in the graph. */
public class FlowNodeRegistry {

    private final Map<String, FlowNodeType> types = new LinkedHashMap<>();

    public FlowNodeRegistry(List<FlowNodeType> types) {
        for (FlowNodeType type : types) {
            if (this.types.put(type.type(), type) != null) {
                throw new IllegalStateException("Two flow node types named " + type.type());
            }
        }
    }

    public Optional<FlowNodeType> find(String type) {
        return Optional.ofNullable(type == null ? null : types.get(type));
    }

    public FlowNodeType get(String type) {
        return find(type).orElseThrow(() -> new IllegalStateException("Unknown flow node type " + type));
    }

    public Set<String> types() {
        return types.keySet();
    }
}
