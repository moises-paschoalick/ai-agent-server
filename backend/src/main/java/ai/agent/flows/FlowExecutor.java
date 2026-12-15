package ai.agent.flows;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;

/**
 * Runs a graph in one thread, with a FIFO queue of (node, msg): each wire gets its own copy of {@code msg}, the first
 * Tool output ends the execution, and before each node it checks cancellation, total time, steps and the size of
 * {@code msg}. A failure goes to the node's error port when it has one; otherwise the result is {"error": ...}.
 * At most {@code max-concurrent} executions run at once; the others wait, and the wait counts in the total time.
 */
public class FlowExecutor {

    static final String NO_RESULT = "The flow ended without a result.";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private record Item(String nodeId, ObjectNode msg) {}

    private final FlowNodeRegistry registry;
    private final FlowSettings settings;
    private final Expressions expressions;
    private final Clock clock;
    private final Semaphore slots;

    public FlowExecutor(FlowNodeRegistry registry, FlowSettings settings, Expressions expressions, Clock clock) {
        this.registry = registry;
        this.settings = settings;
        this.expressions = expressions;
        this.clock = clock;
        this.slots = new Semaphore(settings.maxConcurrent(), true);
    }

    public FlowNodeRegistry registry() {
        return registry;
    }

    /** {@code mask} hides the connection secrets in what is recorded and returned. */
    public FlowRun execute(FlowGraph graph, JsonNode arguments, BooleanSupplier cancelled, UnaryOperator<String> mask) {
        Instant start = clock.instant();
        Instant deadline = start.plus(settings.timeout());
        ExecutionSecrets secrets = new ExecutionSecrets();
        Recorder recorder = new Recorder(start, text -> mask.apply(secrets.mask(text)));
        JsonNode args = arguments == null || arguments.isNull() ? NODES.objectNode() : arguments;

        FlowGraph.Trigger trigger = graph.trigger();
        List<String> problems = args.isObject()
                ? ArgumentValidator.problems(trigger.parameters(), args)
                : List.of("arguments must be a JSON object");
        if (!problems.isEmpty()) {
            return recorder.error(FlowExecution.Status.ERROR, "Invalid arguments for " + trigger.name() + ": " + String.join("; ", problems));
        }

        boolean acquired;
        try {
            acquired = slots.tryAcquire(Math.max(0, deadline.toEpochMilli() - clock.millis()), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return recorder.error(FlowExecution.Status.ERROR, "The flow was interrupted.");
        }
        if (!acquired) {
            return recorder.error(FlowExecution.Status.LIMIT, "The flow waited for a free slot past its time limit of "
                    + settings.timeout().toSeconds() + "s (AGENT_FLOWS_MAX_CONCURRENT=" + settings.maxConcurrent() + ").");
        }
        try {
            return run(graph, args, deadline, cancelled, secrets, recorder);
        } finally {
            slots.release();
        }
    }

    private FlowRun run(FlowGraph graph, JsonNode args, Instant deadline, BooleanSupplier cancelled, ExecutionSecrets secrets,
                        Recorder recorder) {
        ObjectNode first = NODES.objectNode();
        first.set("payload", args.deepCopy());
        recorder.step(FlowGraph.TRIGGER, "tool", "0", args, first, 0, null);

        Deque<Item> queue = new ArrayDeque<>();
        enqueue(graph, FlowGraph.TRIGGER, "0", first, queue);
        int steps = 0;
        while (!queue.isEmpty()) {
            Item item = queue.poll();
            if (cancelled.getAsBoolean()) {
                return recorder.error(FlowExecution.Status.ERROR, "The run was cancelled before node '" + item.nodeId() + "'.");
            }
            if (!clock.instant().isBefore(deadline)) {
                return recorder.error(FlowExecution.Status.LIMIT, "The flow passed its time limit of " + settings.timeout().toSeconds()
                        + "s (AGENT_FLOWS_TIMEOUT) before node '" + item.nodeId() + "'.");
            }
            if (steps >= settings.maxSteps()) {
                return recorder.error(FlowExecution.Status.LIMIT, "The flow passed the limit of " + settings.maxSteps()
                        + " steps (AGENT_FLOWS_MAX_STEPS); check it for a cycle.");
            }
            long size = JSON.writeValueAsBytes(item.msg()).length;
            if (size > settings.maxMsgBytes()) {
                return recorder.error(FlowExecution.Status.LIMIT, "msg reached " + size + " bytes before node '" + item.nodeId()
                        + "', over the limit of " + settings.maxMsgBytes() + " (AGENT_FLOWS_MAX_MSG_BYTES).");
            }
            steps++;

            FlowGraph.Node node = graph.node(item.nodeId());
            FlowNodeType type = registry.get(node.type());
            JsonNode input = item.msg().deepCopy();
            Instant nodeStart = clock.instant();
            NodeContext ctx = new NodeContext(node.id(), deadline, cancelled, expressions, clock, secrets);
            NodeResult result;
            try {
                result = type.run(item.msg(), node.config(), ctx);
            } catch (RuntimeException e) {
                String message = e instanceof NodeFailure || e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                long took = clock.millis() - nodeStart.toEpochMilli();
                if (!node.errorPort()) {
                    recorder.step(node.id(), node.type(), null, input, null, took, message);
                    return recorder.error(FlowExecution.Status.ERROR, "Node '" + node.id() + "' (" + node.type() + ") failed: " + message);
                }
                ObjectNode failed = input.deepCopy() instanceof ObjectNode o ? o : NODES.objectNode();
                ObjectNode error = failed.putObject("error");
                error.put("message", message);
                error.put("node", node.id());
                recorder.step(node.id(), node.type(), FlowGraph.ERROR_PORT, input, failed, took, message);
                enqueue(graph, node.id(), FlowGraph.ERROR_PORT, failed, queue);
                continue;
            }
            long took = clock.millis() - nodeStart.toEpochMilli();
            if (result.finished()) {
                recorder.step(node.id(), node.type(), null, input, result.result(), took, null);
                return recorder.success(JSON.writeValueAsString(result.result()));
            }
            if (result.outputs().isEmpty()) {
                recorder.step(node.id(), node.type(), null, input, null, took, null);
            }
            for (NodeResult.Output output : result.outputs()) {
                recorder.step(node.id(), node.type(), String.valueOf(output.port()), input, output.msg(), took, null);
                enqueue(graph, node.id(), String.valueOf(output.port()), output.msg(), queue);
            }
        }
        return recorder.error(FlowExecution.Status.ERROR, NO_RESULT);
    }

    private static void enqueue(FlowGraph graph, String source, String port, ObjectNode msg, Deque<Item> queue) {
        for (FlowGraph.Edge edge : graph.edges()) {
            String edgePort = edge.sourcePort() == null ? "0" : edge.sourcePort();
            if (edge.source().equals(source) && edgePort.equals(port)) {
                queue.add(new Item(edge.target(), msg.deepCopy()));
            }
        }
    }

    /** The steps and the final outcome, with secrets masked and each step cut for the record. */
    private final class Recorder {

        private final Instant start;
        private final UnaryOperator<String> mask;
        private final List<FlowExecution.Step> steps = new ArrayList<>();

        Recorder(Instant start, UnaryOperator<String> mask) {
            this.start = start;
            this.mask = mask;
        }

        void step(String nodeId, String type, String port, JsonNode input, JsonNode output, long durationMs, String error) {
            steps.add(new FlowExecution.Step(nodeId, type, port, record(input), record(output), durationMs,
                    error == null ? null : mask.apply(error)));
        }

        private JsonNode record(JsonNode value) {
            if (value == null) {
                return null;
            }
            String text = mask.apply(JSON.writeValueAsString(value));
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            if (bytes.length <= FlowExecution.MAX_STEP_BYTES) {
                return JSON.readTree(text);
            }
            ObjectNode cut = NODES.objectNode();
            cut.put("truncated", true);
            cut.put("bytes", bytes.length);
            cut.put("preview", new String(bytes, 0, FlowExecution.MAX_STEP_BYTES, StandardCharsets.UTF_8));
            return cut;
        }

        FlowRun success(String result) {
            return new FlowRun(FlowExecution.Status.SUCCESS, mask.apply(result), null, steps, start.getEpochSecond(), elapsed());
        }

        FlowRun error(FlowExecution.Status status, String message) {
            String masked = mask.apply(message);
            ObjectNode result = NODES.objectNode().put("error", masked);
            return new FlowRun(status, JSON.writeValueAsString(result), masked, steps, start.getEpochSecond(), elapsed());
        }

        private long elapsed() {
            return clock.millis() - start.toEpochMilli();
        }
    }
}
