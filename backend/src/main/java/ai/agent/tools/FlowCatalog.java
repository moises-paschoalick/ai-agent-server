package ai.agent.tools;

import java.util.List;
import java.util.Optional;

/** The tools of the published flows, as the catalog shows them (empty when flows are off). */
public interface FlowCatalog {

    record PublishedFlow(String flowId, int version, ToolDefinition tool) {}

    List<PublishedFlow> published();

    default Optional<PublishedFlow> find(String name) {
        return published().stream().filter(f -> f.tool().name().equals(name)).findFirst();
    }

    /** The definition an assistant keeps for a function that names a flow, published or not (empty when flows are off). */
    default Optional<ToolDefinition> definitionOf(String name) {
        return Optional.empty();
    }

    static FlowCatalog none() {
        return List::of;
    }
}
