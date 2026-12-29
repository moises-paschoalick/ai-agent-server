package ai.agent.api.v1.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.List;

/**
 * OpenAI "thread.run.step", with what the server knows besides: the model call that made the step ({@code model},
 * {@code usage}, {@code latency_ms}) and, for each tool, its kind, duration and flow execution. A client of the
 * Assistants API ignores the extra fields.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunStepView(String id, String object, long createdAt, String runId, String threadId, String assistantId,
                          String type, String status, Long completedAt, Details stepDetails,
                          String model, RunView.Usage usage, Long latencyMs) {

    public static final String TOOL_CALLS = "tool_calls";
    public static final String MESSAGE_CREATION = "message_creation";

    /** {@code tool_calls} or {@code message_creation}, with the matching field. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Details(String type, List<ToolCall> toolCalls, MessageCreation messageCreation) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record MessageCreation(String messageId) {}

    /** {@code output} is null while the tool has no result (a client tool waiting). */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ToolCall(String id, String type, Function function, String kind, Long durationMs, FlowRun flowExecution, McpCall mcp) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Function(String name, String arguments, String output, Boolean outputTruncated) {}

    /** The MCP server of the tool and, when the call failed, why ({@code mcp_timeout} and others). */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record McpCall(String serverId, String serverLabel, String errorCode) {}

    /** The execution of a flow tool: {@code GET /flows/{flow_id}/executions/{id}} has its node steps. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record FlowRun(String flowId, String id, String status, long durationMs) {}
}
