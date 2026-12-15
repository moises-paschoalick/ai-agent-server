package ai.agent.tools;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * API representation of a tool, with its kind; {@code flowId} and {@code flowVersion} only for the tool of a flow.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ToolView(String name, String description, Map<String, Object> parameters, boolean strict, ToolKind kind,
                       @JsonProperty("flow_id") String flowId, @JsonProperty("flow_version") Integer flowVersion) {

    static ToolView of(ToolDefinition tool, ToolKind kind) {
        return new ToolView(tool.name(), tool.description(), tool.parameters(), tool.strict(), kind, null, null);
    }

    static ToolView of(FlowCatalog.PublishedFlow flow) {
        ToolDefinition tool = flow.tool();
        return new ToolView(tool.name(), tool.description(), tool.parameters(), tool.strict(), ToolKind.FLOW, flow.flowId(), flow.version());
    }
}
