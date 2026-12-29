package ai.agent.controller;

import ai.agent.api.v1.dto.RunStepView;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Which tool calls count as failed in the playground list. */
class PlaygroundFailedToolTest {

    private static RunStepView.ToolCall call(String kind, String output, String flowStatus) {
        return new RunStepView.ToolCall("call_1", "function", new RunStepView.Function("t", "{}", output, null), kind, 5L,
                flowStatus == null ? null : new RunStepView.FlowRun("flow_1", "fexec_1", flowStatus, 5), null);
    }

    private static RunStepView.ToolCall mcp(String output, String errorCode) {
        return new RunStepView.ToolCall("call_1", "function", new RunStepView.Function("t", "{}", output, null), "mcp", 5L, null,
                new RunStepView.McpCall("mcps_1", "exa", errorCode));
    }

    @Test
    void anMcpToolFailsByItsCodeAndNotByItsText() {
        assertThat(RunItems.failed(mcp("Error: the service is unavailable.", "mcp_unavailable"))).isTrue();
        assertThat(RunItems.failed(mcp("Error: is the title of a page", null))).isFalse();
    }

    @Test
    void flowErrorsSystemErrorsAndToolsThatNeverRanAreFailures() {
        assertThat(RunItems.failed(call("flow", "{}", "error"))).isTrue();
        assertThat(RunItems.failed(call("flow", "{}", "success"))).isFalse();
        assertThat(RunItems.failed(call("system", "Error: timeout", null))).isTrue();
        assertThat(RunItems.failed(call("client", "Error: is just text here", null))).isFalse();
        assertThat(RunItems.failed(call("client", "Tool call not executed.", null))).isTrue();
        assertThat(RunItems.failed(call("unknown", "Unknown tool 'x'.", null))).isTrue();
        assertThat(RunItems.failed(call("client", null, null))).isFalse();
    }
}
