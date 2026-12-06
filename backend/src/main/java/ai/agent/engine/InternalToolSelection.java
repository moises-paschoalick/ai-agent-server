package ai.agent.engine;

import java.util.Collection;
import java.util.Set;

/** Which internal tools an execution may offer and run: none (the default), all of them, or the named ones. */
public record InternalToolSelection(Set<String> names) {

    private static final InternalToolSelection NONE = new InternalToolSelection(Set.of());

    public InternalToolSelection {
        names = names == null ? null : Set.copyOf(names);
    }

    public static InternalToolSelection none() {
        return NONE;
    }

    public static InternalToolSelection all() {
        return new InternalToolSelection(null);
    }

    public static InternalToolSelection only(Collection<String> names) {
        return new InternalToolSelection(Set.copyOf(names));
    }

    public boolean allows(String name) {
        return names == null || names.contains(name);
    }
}
