package ai.agent.controller;

import ai.agent.api.v1.dto.RunStepView;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Which tool calls count as failed in the playground list. */
class PlaygroundFailedToolTest {

    private static RunStepView.ToolCall call(String kind, String output, String flowStatus) {
        return new RunStepView.ToolCall("call_1", "function", new RunStepView.Function("t", "{}", output, null), kind, 5L,
                flowStatus == null ? null : new RunStepView.FlowRun("flow_1", "fexec_1", flowStatus, 5));
    }

    @Test
    void flowErrorsSystemErrorsAndToolsThatNeverRanAreFailures() {
        assertThat(PlaygroundController.failed(call("flow", "{}", "error"))).isTrue();
        assertThat(PlaygroundController.failed(call("flow", "{}", "success"))).isFalse();
        assertThat(PlaygroundController.failed(call("system", "Error: timeout", null))).isTrue();
        assertThat(PlaygroundController.failed(call("client", "Error: is just text here", null))).isFalse();
        assertThat(PlaygroundController.failed(call("client", "Tool call not executed.", null))).isTrue();
        assertThat(PlaygroundController.failed(call("unknown", "Unknown tool 'x'.", null))).isTrue();
        assertThat(PlaygroundController.failed(call("client", null, null))).isFalse();
    }
}
