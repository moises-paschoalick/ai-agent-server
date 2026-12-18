package ai.agent.api.v1;

import ai.agent.api.v1.dto.RunStepView;
import ai.agent.audit.AuditEvent;
import ai.agent.audit.InMemoryAuditLog;
import ai.agent.flows.FlowExecution;
import ai.agent.flows.InMemoryFlowExecutionStore;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
import ai.agent.runs.Run;
import ai.agent.runs.RunStatus;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RunStepsTest {

    private static final String THREAD = "thread_1";
    private static final String RUN = "run_1";

    private final InMemoryAuditLog audit = new InMemoryAuditLog();
    private final InMemoryFlowExecutionStore executions = new InMemoryFlowExecutionStore(10);
    private final RunSteps steps = new RunSteps(audit, executions);

    private static Run run(RunStatus status) {
        return new Run(RUN, THREAD, "asst_1", 1, status, List.of(), null, null, null, null, null, null, null,
                "stub:m", null, List.of(), Map.of(), null, null, null, null, null);
    }

    private void modelCall(String outcome, int tokens, long ms) {
        audit.record(AuditEvent.of(AuditEvent.LLM_CALL).withScope(THREAD, RUN, "asst_1")
                .withCall("stub:m", ms, tokens - 10, 10, tokens).withOutcome(outcome, null));
    }

    private void toolCall(String name, String kind, long ms) {
        audit.record(AuditEvent.of(AuditEvent.TOOL_CALL).withScope(THREAD, RUN, "asst_1").withTool(name, ms).withOutcome(kind, null));
    }

    @Test
    void aRoundOfToolsAndTheAnswerComeInOrderWithTheModelCalls() {
        ToolCall order = new ToolCall("call_1", "buscar_pedido", "{\"id\":\"A1\"}");
        ToolCall clock = new ToolCall("call_2", "now", "{}");
        StoredMessage asks = StoredMessage.assistantToolCalls(THREAD, "", List.of(order, clock), "turn", RUN, "asst_1");
        modelCall("tool_call", 120, 800);
        toolCall("now", "system", 1);
        toolCall("buscar_pedido", "internal", 40);
        StoredMessage orderResult = StoredMessage.toolResult(THREAD, order, "{\"status\":\"pago\"}", "turn", RUN);
        StoredMessage clockResult = StoredMessage.toolResult(THREAD, clock, "12:00", "turn", RUN);
        modelCall("message", 200, 600);
        StoredMessage answer = StoredMessage.assistantText(THREAD, "Seu pedido está pago.", RUN, "asst_1");
        StoredMessage otherRun = StoredMessage.assistantText(THREAD, "outra run", "run_2", "asst_1");

        List<RunStepView> result = steps.of(run(RunStatus.COMPLETED),
                List.of(StoredMessage.user(THREAD, "cadê meu pedido?"), asks, orderResult, clockResult, answer, otherRun));

        assertThat(result).extracting(RunStepView::type).containsExactly("tool_calls", "message_creation");
        RunStepView first = result.get(0);
        assertThat(first.status()).isEqualTo("completed");
        assertThat(first.model()).isEqualTo("stub:m");
        assertThat(first.usage().totalTokens()).isEqualTo(120);
        assertThat(first.latencyMs()).isEqualTo(800);
        List<RunStepView.ToolCall> tools = first.stepDetails().toolCalls();
        assertThat(tools).extracting(t -> t.function().name()).containsExactly("buscar_pedido", "now");
        assertThat(tools.get(0).function().arguments()).isEqualTo("{\"id\":\"A1\"}");
        assertThat(tools.get(0).function().output()).isEqualTo("{\"status\":\"pago\"}");
        // Matched by name, not by the order of the audit events
        assertThat(tools.get(0).kind()).isEqualTo("internal");
        assertThat(tools.get(0).durationMs()).isEqualTo(40);
        assertThat(tools.get(1).kind()).isEqualTo("system");

        RunStepView second = result.get(1);
        assertThat(second.stepDetails().messageCreation().messageId()).isEqualTo(answer.id());
        assertThat(second.latencyMs()).isEqualTo(600);
        assertThat(result).extracting(RunStepView::id).containsExactly("step_" + asks.id(), "step_" + answer.id());
    }

    @Test
    void aClientToolWithoutItsResultLeavesTheStepInProgress() {
        ToolCall call = new ToolCall("call_1", "abrir_chamado", "{}");
        toolCall("abrir_chamado", "client", 0);
        List<RunStepView> result = steps.of(run(RunStatus.REQUIRES_ACTION),
                List.of(StoredMessage.assistantToolCalls(THREAD, "", List.of(call), "turn", RUN, "asst_1")));

        assertThat(result).singleElement().satisfies(step -> {
            assertThat(step.status()).isEqualTo("in_progress");
            assertThat(step.completedAt()).isNull();
            assertThat(step.stepDetails().toolCalls().get(0).function().output()).isNull();
            assertThat(step.stepDetails().toolCalls().get(0).kind()).isEqualTo("client");
        });
    }

    @Test
    void aFlowToolPointsToItsExecution() {
        ToolCall call = new ToolCall("call_9", "buscar_pedido", "{\"id\":\"A1\"}");
        executions.save(new FlowExecution("fexec_1", "flow_1", 3, THREAD, RUN, "call_9", FlowExecution.Status.SUCCESS, 1, 95,
                "{\"status\":\"pago\"}", null, List.of()));
        toolCall("buscar_pedido", "flow", 97);
        List<RunStepView> result = steps.of(run(RunStatus.COMPLETED), List.of(
                StoredMessage.assistantToolCalls(THREAD, "", List.of(call), "turn", RUN, "asst_1"),
                StoredMessage.toolResult(THREAD, call, "{\"status\":\"pago\"}", "turn", RUN)));

        RunStepView.ToolCall tool = result.get(0).stepDetails().toolCalls().get(0);
        assertThat(tool.kind()).isEqualTo("flow");
        assertThat(tool.durationMs()).isEqualTo(95);
        assertThat(tool.flowExecution()).isEqualTo(new RunStepView.FlowRun("flow_1", "fexec_1", "success", 95));
    }

    @Test
    void aLongOutputIsCutAndMarked() {
        ToolCall call = new ToolCall("call_1", "relatorio", "{}");
        List<RunStepView> result = steps.of(run(RunStatus.COMPLETED), List.of(
                StoredMessage.assistantToolCalls(THREAD, "", List.of(call), "turn", RUN, "asst_1"),
                StoredMessage.toolResult(THREAD, call, "x".repeat(50_000), "turn", RUN)));

        RunStepView.Function function = result.get(0).stepDetails().toolCalls().get(0).function();
        assertThat(function.output()).hasSize(RunSteps.MAX_OUTPUT_CHARS);
        assertThat(function.outputTruncated()).isTrue();
    }

    @Test
    void withoutAuditTheStepsStillHaveTheToolsFromTheThread() {
        ToolCall call = new ToolCall("call_1", "buscar_pedido", "{}");
        List<RunStepView> result = steps.of(run(RunStatus.COMPLETED), List.of(
                StoredMessage.assistantToolCalls(THREAD, "", List.of(call), "turn", RUN, "asst_1"),
                StoredMessage.toolResult(THREAD, call, "ok", "turn", RUN),
                StoredMessage.assistantText(THREAD, "pronto", RUN, "asst_1")));

        assertThat(result).hasSize(2);
        assertThat(result.get(0).model()).isNull();
        assertThat(result.get(0).latencyMs()).isNull();
        RunStepView.ToolCall tool = result.get(0).stepDetails().toolCalls().get(0);
        assertThat(tool.kind()).isEqualTo("unknown");
        assertThat(tool.durationMs()).isNull();
        assertThat(tool.function().output()).isEqualTo("ok");
    }
}
