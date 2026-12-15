package ai.agent.engine;

import java.util.Collection;
import java.util.Set;

/** Which flow tools an execution may offer and run: none (the default) or the named ones, declared by the assistant. */
public record FlowToolSelection(Set<String> names) {

    private static final FlowToolSelection NONE = new FlowToolSelection(Set.of());

    public FlowToolSelection {
        names = names == null ? Set.of() : Set.copyOf(names);
    }

    public static FlowToolSelection none() {
        return NONE;
    }

    public static FlowToolSelection only(Collection<String> names) {
        return new FlowToolSelection(Set.copyOf(names));
    }

    public boolean allows(String name) {
        return names.contains(name);
    }
}
