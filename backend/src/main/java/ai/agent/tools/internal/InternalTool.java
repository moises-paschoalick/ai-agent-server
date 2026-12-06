package ai.agent.tools.internal;

import ai.agent.tools.ToolDefinition;

/**
 * A tool run by the server that calls an external provider: it may be slow and cost money, and it
 * may produce media files. It never stores anything itself: the engine stores the media and tells
 * the model their ids. A failure should come back as {@link InternalToolResult#failure}; an
 * exception is turned into one by the engine.
 */
public interface InternalTool {

    ToolDefinition definition();

    default String name() {
        return definition().name();
    }

    InternalToolResult execute(InternalToolCall call);
}
