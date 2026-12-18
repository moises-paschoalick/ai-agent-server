package ai.agent.tools;

/**
 * Told when the tool a flow declares changes, so the copies kept by assistants stay equal to the flow's
 * (the flow decides its tool). Called inside the flow change, after it is stored.
 */
public interface FlowToolListener {

    /** The tool now has this definition; {@code previousName} is the name it had (the same when not renamed). */
    void toolChanged(String previousName, ToolDefinition tool);

    /** No flow declares this name any more. */
    void toolRemoved(String name);

    static FlowToolListener none() {
        return new FlowToolListener() {
            @Override
            public void toolChanged(String previousName, ToolDefinition tool) {
            }

            @Override
            public void toolRemoved(String name) {
            }
        };
    }
}
