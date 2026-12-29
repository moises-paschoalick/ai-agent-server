package ai.agent.api.v1;

import ai.agent.api.v1.dto.RunStepView;
import ai.agent.api.v1.dto.RunView;
import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditQuery;
import ai.agent.flows.FlowExecutionStore;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
import ai.agent.runs.Run;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The steps of a run, put together from what is already kept (design D2 of run-log): the messages the run wrote in
 * the thread are the source; the audit events add the model call and the duration of each tool, and the flow
 * executions add the run of each flow tool. Without the audit, a step still has its tools, arguments and outputs.
 */
public class RunSteps {

    /** An output over this is cut: the log is for reading, the whole result stays in the thread. */
    static final int MAX_OUTPUT_CHARS = 16_000;

    private static final Set<String> ANSWERED = Set.of("tool_call", "message");

    private final AuditLog audit;
    private final FlowExecutionStore executions;

    public RunSteps(AuditLog audit, FlowExecutionStore executions) {
        this.audit = audit;
        this.executions = executions;
    }

    /** In the order they happened. {@code messages}: the whole thread; only those of the run are read. */
    public List<RunStepView> of(Run run, List<StoredMessage> messages) {
        List<StoredMessage> mine = messages.stream().filter(m -> run.id().equals(m.runId())).toList();
        Map<String, StoredMessage> results = new HashMap<>();
        // By call id in the whole thread: the result of a client tool arrives later and is stored without the run id
        messages.stream().filter(m -> m.role() == StoredMessage.Role.TOOL && m.toolCallId() != null).forEach(m -> results.putIfAbsent(m.toolCallId(), m));

        List<AuditEvent> events = new ArrayList<>(audit.query(new AuditQuery(null, run.id(), null, null, null, AuditQuery.MAX_LIMIT)));
        events.sort(Comparator.comparing(AuditEvent::at).thenComparing(e -> e.id() == null ? 0L : e.id()));
        LinkedList<AuditEvent> modelCalls = new LinkedList<>(events.stream()
                .filter(e -> AuditEvent.LLM_CALL.equals(e.type()) && ANSWERED.contains(e.outcome())).toList());
        List<AuditEvent> toolEvents = new ArrayList<>(events.stream().filter(e -> AuditEvent.TOOL_CALL.equals(e.type())).toList());

        List<RunStepView> steps = new ArrayList<>();
        for (StoredMessage m : mine) {
            if (m.role() != StoredMessage.Role.ASSISTANT) {
                continue;
            }
            boolean asksTools = !m.toolCalls().isEmpty();
            if (!asksTools && (m.content() == null || m.content().isEmpty())) {
                continue;
            }
            AuditEvent call = modelCalls.poll();
            String model = call == null ? null : call.model();
            RunView.Usage usage = call == null || call.totalTokens() == null ? null
                    : new RunView.Usage(zero(call.promptTokens()), zero(call.completionTokens()), call.totalTokens());
            Long latency = call == null ? null : call.latencyMs();
            if (asksTools) {
                List<RunStepView.ToolCall> tools = m.toolCalls().stream().map(t -> tool(run, t, results.get(t.id()), toolEvents)).toList();
                boolean waiting = tools.stream().anyMatch(t -> t.function().output() == null);
                long done = m.toolCalls().stream().map(t -> results.get(t.id())).filter(r -> r != null)
                        .mapToLong(StoredMessage::createdAt).max().orElse(m.createdAt());
                steps.add(new RunStepView(stepId(m), "thread.run.step", m.createdAt(), run.id(), run.threadId(), run.assistantId(),
                        RunStepView.TOOL_CALLS, waiting ? "in_progress" : "completed", waiting ? null : done,
                        new RunStepView.Details(RunStepView.TOOL_CALLS, tools, null), model, usage, latency));
            } else {
                steps.add(new RunStepView(stepId(m), "thread.run.step", m.createdAt(), run.id(), run.threadId(), run.assistantId(),
                        RunStepView.MESSAGE_CREATION, "completed", m.createdAt(),
                        new RunStepView.Details(RunStepView.MESSAGE_CREATION, null, new RunStepView.MessageCreation(m.id())), model, usage, latency));
            }
        }
        return steps;
    }

    private RunStepView.ToolCall tool(Run run, ToolCall call, StoredMessage result, List<AuditEvent> toolEvents) {
        // The first audit event of this tool not taken yet: tools of the same name are matched in order
        AuditEvent event = toolEvents.stream().filter(e -> call.name().equals(e.toolName())).findFirst().orElse(null);
        if (event != null) {
            toolEvents.remove(event);
        }
        String output = result == null ? null : result.content() == null ? "" : result.content();
        Boolean truncated = null;
        if (output != null && output.length() > MAX_OUTPUT_CHARS) {
            output = output.substring(0, MAX_OUTPUT_CHARS);
            truncated = true;
        }
        RunStepView.FlowRun flow = executions.findByToolCall(run.id(), call.id())
                .map(x -> new RunStepView.FlowRun(x.flowId(), x.id(), x.status().json(), x.durationMs())).orElse(null);
        String kind = flow != null ? "flow" : event != null && event.outcome() != null ? event.outcome() : "unknown";
        Long duration = flow != null ? Long.valueOf(flow.durationMs()) : event == null ? null : event.latencyMs();
        return new RunStepView.ToolCall(call.id(), "function",
                new RunStepView.Function(call.name(), call.argumentsJson(), output, truncated), kind, duration, flow, mcp(event));
    }

    private static RunStepView.McpCall mcp(AuditEvent event) {
        return event == null || !AuditEvent.MCP.equals(event.outcome()) ? null : new RunStepView.McpCall(
                String.valueOf(event.detail().get("server_id")), String.valueOf(event.detail().get("server_label")), event.errorCode());
    }

    private static String stepId(StoredMessage m) {
        return "step_" + m.id();
    }

    private static int zero(Integer value) {
        return value == null ? 0 : value;
    }
}
