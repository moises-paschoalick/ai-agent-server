package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A flow: the draft being edited, its published versions and which one answers runs ({@code publishedVersion}
 * null: none). {@code name} is a label for people; the tool name is in the trigger. {@code lastTestArguments}:
 * the arguments of the last test, offered again in the next one.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record Flow(String id, String name, FlowGraph draft, List<FlowVersion> versions, Integer publishedVersion,
                   JsonNode lastTestArguments, long createdAt, long updatedAt) {

    public Flow {
        versions = versions == null ? List.of() : List.copyOf(versions);
    }

    public Optional<FlowVersion> published() {
        return publishedVersion == null ? Optional.empty() : version(publishedVersion);
    }

    public Optional<FlowVersion> version(int number) {
        return versions.stream().filter(v -> v.version() == number).findFirst();
    }

    public int lastVersion() {
        return versions.stream().map(FlowVersion::version).max(Comparator.naturalOrder()).orElse(0);
    }

    /**
     * The trigger assistants declare for this flow: the published one; when unpublished, the one of the last version
     * published; when never published, the draft's.
     */
    public FlowGraph.Trigger toolTrigger() {
        Optional<FlowVersion> version = published().or(() -> version(lastVersion()));
        return version.map(v -> v.graph().trigger()).orElse(draft == null ? null : draft.trigger());
    }

    /** The name of {@link #toolTrigger()}, or null. */
    public String toolName() {
        FlowGraph.Trigger trigger = toolTrigger();
        return trigger == null ? null : trigger.name();
    }

    /** The tool name of the published version, or null. */
    public String publishedToolName() {
        return published().map(v -> v.graph().trigger() == null ? null : v.graph().trigger().name()).orElse(null);
    }
}
