package ai.agent.flows;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static ai.agent.flows.TestFlows.*;
import static org.assertj.core.api.Assertions.assertThat;

class FlowExecutorTest {

    /** A node that runs {@code action} and goes out through port 0, or fails when {@code action} throws. */
    private record TestNode(String type, Consumer<ObjectNode> action) implements FlowNodeType {
        @Override
        public List<String> validate(JsonNode config) {
            return List.of();
        }

        @Override
        public NodeResult run(ObjectNode msg, JsonNode config, NodeContext ctx) {
            action.accept(msg);
            return NodeResult.to(0, msg);
        }
    }

    private static final FlowGraph.Node OUT = node("out", "tool-output", "{}");
    private static final TestNode FAIL = new TestNode("fail", m -> {
        throw new NodeFailure("timeout calling the API");
    });

    private static FlowSettings settings(int maxConcurrent, Duration timeout, long maxMsgBytes) {
        FlowSettings d = FlowSettings.defaults();
        return new FlowSettings(true, Set.of(), d.env(), d.executionRetention(), maxConcurrent, timeout, d.maxSteps(), maxMsgBytes,
                d.httpMaxBytes(), d.httpTimeout(), d.postgresStatementTimeout(), d.postgresMaxRows(), d.memoryExecutions());
    }

    private static FlowExecutor executor(FlowNodeType... extra) {
        return executor(FlowSettings.defaults(), extra);
    }

    private static FlowExecutor executor(FlowSettings settings, FlowNodeType... extra) {
        return new FlowExecutor(registry(extra), settings, expressions(), Clock.systemUTC());
    }

    private static FlowRun run(FlowExecutor executor, FlowGraph g, String args) {
        return executor.execute(g, json(args), () -> false, s -> s);
    }

    private static String set(String path, String value) {
        return "{\"operations\":[{\"op\":\"set\",\"path\":\"" + path + "\",\"value\":" + value + "}]}";
    }

    @Test
    void payloadIsTheArgumentsAndToolOutputIsTheResult() {
        FlowGraph g = graph("get_order", List.of(node("s", "set", set("msg.payload.status", "\"sent\"")), OUT),
                List.of(edge("trigger", "0", "s"), edge("s", "0", "out")));
        FlowRun r = run(executor(), g, "{\"id\":\"A1\"}");
        assertThat(r.status()).isEqualTo(FlowExecution.Status.SUCCESS);
        assertThat(json(r.result())).isEqualTo(json("{\"id\":\"A1\",\"status\":\"sent\"}"));
        assertThat(r.steps()).extracting(FlowExecution.Step::nodeId).containsExactly("trigger", "s", "out");
        assertThat(r.steps().get(1).input()).isEqualTo(json("{\"payload\":{\"id\":\"A1\"}}"));
    }

    @Test
    void missingRequiredArgumentRunsNoNode() {
        FlowGraph g = graph("get_order", List.of(OUT), List.of(edge("trigger", "0", "out")));
        FlowRun r = run(executor(), g, "{}");
        assertThat(r.status()).isEqualTo(FlowExecution.Status.ERROR);
        assertThat(json(r.result()).get("error").asString()).contains("missing required argument 'id'");
        assertThat(r.steps()).isEmpty();
        assertThat(json(run(executor(), g, "{\"id\":5}").result()).get("error").asString()).contains("arguments.id must be string");
    }

    @Test
    void cycleStopsAtTheStepLimit() {
        FlowGraph g = graph("t", List.of(node("a", "set", set("msg.x", "1")), node("b", "set", set("msg.y", "2")), OUT),
                List.of(edge("trigger", "0", "a"), edge("a", "0", "b"), edge("b", "0", "a")));
        FlowRun r = run(executor(), g, "{\"id\":\"1\"}");
        assertThat(r.status()).isEqualTo(FlowExecution.Status.LIMIT);
        assertThat(r.result()).contains("200 steps").contains("AGENT_FLOWS_MAX_STEPS");
        assertThat(r.steps()).hasSize(201); // trigger + 200 nodes
    }

    @Test
    void failureWithoutErrorPortBecomesTheResult() {
        FlowGraph g = graph("t", List.of(node("http", "fail", "{}"), OUT), List.of(edge("trigger", "0", "http"), edge("http", "0", "out")));
        FlowRun r = run(executor(FAIL), g, "{\"id\":\"1\"}");
        assertThat(r.status()).isEqualTo(FlowExecution.Status.ERROR);
        assertThat(json(r.result())).isEqualTo(json("{\"error\":\"Node 'http' (fail) failed: timeout calling the API\"}"));
        assertThat(r.steps().getLast().error()).isEqualTo("timeout calling the API");
    }

    @Test
    void failureWithErrorPortFollowsItWithMsgError() {
        FlowGraph g = graph("t", List.of(nodeWithErrorPort("http", "fail", "{}"), node("out", "tool-output", "{\"path\":\"msg.error\"}")),
                List.of(edge("trigger", "0", "http"), edge("http", "error", "out")));
        FlowRun r = run(executor(FAIL), g, "{\"id\":\"1\"}");
        assertThat(r.status()).isEqualTo(FlowExecution.Status.SUCCESS);
        assertThat(json(r.result())).isEqualTo(json("{\"message\":\"timeout calling the API\",\"node\":\"http\"}"));
        assertThat(r.steps().get(1).port()).isEqualTo("error");
    }

    @Test
    void endingWithoutToolOutput() {
        FlowGraph g = graph("t", List.of(node("sw", "switch", "{\"property\":\"msg.payload.id\",\"rules\":[{\"op\":\"eq\",\"value\":\"x\"}]}"), OUT),
                List.of(edge("trigger", "0", "sw"), edge("sw", "0", "out")));
        FlowRun r = run(executor(), g, "{\"id\":\"1\"}");
        assertThat(json(r.result())).isEqualTo(json("{\"error\":\"The flow ended without a result.\"}"));
    }

    @Test
    void eachWireGetsItsOwnCopyAndTheFirstToolOutputWins() {
        FlowGraph g = graph("t", List.of(node("a", "set", set("msg.payload.branch", "\"a\"")), node("b", "set", set("msg.payload.branch", "\"b\"")),
                        node("outA", "tool-output", "{}"), node("outB", "tool-output", "{}")),
                List.of(edge("trigger", "0", "a"), edge("trigger", "0", "b"), edge("a", "0", "outA"), edge("b", "0", "outB")));
        FlowRun r = run(executor(), g, "{\"id\":\"1\"}");
        assertThat(json(r.result())).isEqualTo(json("{\"id\":\"1\",\"branch\":\"a\"}"));
        assertThat(r.steps()).extracting(FlowExecution.Step::nodeId).containsExactly("trigger", "a", "b", "outA");
        assertThat(r.steps().get(2).input()).isEqualTo(json("{\"payload\":{\"id\":\"1\"}}"));
    }

    @Test
    void cancellationStopsBeforeTheNextNode() {
        AtomicBoolean cancel = new AtomicBoolean();
        TestNode cancelling = new TestNode("cancel", m -> cancel.set(true));
        FlowGraph g = graph("t", List.of(node("c", "cancel", "{}"), OUT), List.of(edge("trigger", "0", "c"), edge("c", "0", "out")));
        FlowRun r = executor(cancelling).execute(g, json("{\"id\":\"1\"}"), cancel::get, s -> s);
        assertThat(r.status()).isEqualTo(FlowExecution.Status.ERROR);
        assertThat(r.result()).contains("cancelled before node 'out'");
        assertThat(r.steps()).extracting(FlowExecution.Step::nodeId).containsExactly("trigger", "c");
    }

    @Test
    void timeAndSizeLimits() {
        TestNode slow = new TestNode("slow", m -> sleep(300));
        FlowGraph g = graph("t", List.of(node("s", "slow", "{}"), OUT), List.of(edge("trigger", "0", "s"), edge("s", "0", "out")));
        FlowRun late = run(executor(settings(20, Duration.ofMillis(200), 1024 * 1024), slow), g, "{\"id\":\"1\"}");
        assertThat(late.status()).isEqualTo(FlowExecution.Status.LIMIT);
        assertThat(late.result()).contains("AGENT_FLOWS_TIMEOUT");

        TestNode grow = new TestNode("grow", m -> m.put("big", "x".repeat(2000)));
        FlowGraph g2 = graph("t", List.of(node("g", "grow", "{}"), OUT), List.of(edge("trigger", "0", "g"), edge("g", "0", "out")));
        FlowRun big = run(executor(settings(20, Duration.ofSeconds(30), 1000), grow), g2, "{\"id\":\"1\"}");
        assertThat(big.status()).isEqualTo(FlowExecution.Status.LIMIT);
        assertThat(big.result()).contains("AGENT_FLOWS_MAX_MSG_BYTES");
    }

    @Test
    void secretsAreMaskedInStepsAndResult() {
        FlowGraph g = graph("t", List.of(node("s", "set", set("msg.payload.token", "\"tok-123\"")), OUT),
                List.of(edge("trigger", "0", "s"), edge("s", "0", "out")));
        FlowRun r = executor().execute(g, json("{\"id\":\"1\"}"), () -> false, s -> s.replace("tok-123", "****"));
        assertThat(r.result()).doesNotContain("tok-123").contains("****");
        assertThat(r.steps().toString()).doesNotContain("tok-123");
    }

    @Test
    void theExecutionPastTheLimitWaits() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(20);
        TestNode block = new TestNode("block", m -> {
            started.countDown();
            await(release);
        });
        FlowExecutor executor = executor(settings(20, Duration.ofSeconds(30), 1024 * 1024), block);
        FlowGraph g = graph("t", List.of(node("b", "block", "{}"), OUT), List.of(edge("trigger", "0", "b"), edge("b", "0", "out")));
        FlowGraph quick = graph("t", List.of(OUT), List.of(edge("trigger", "0", "out")));
        ExecutorService pool = Executors.newFixedThreadPool(21);
        try {
            List<Future<FlowRun>> running = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                running.add(pool.submit(() -> run(executor, g, "{\"id\":\"1\"}")));
            }
            assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
            Future<FlowRun> twentyFirst = pool.submit(() -> run(executor, quick, "{\"id\":\"1\"}"));
            Thread.sleep(200);
            assertThat(twentyFirst.isDone()).isFalse();
            release.countDown();
            assertThat(twentyFirst.get(10, TimeUnit.SECONDS).status()).isEqualTo(FlowExecution.Status.SUCCESS);
            for (Future<FlowRun> f : running) {
                assertThat(f.get(10, TimeUnit.SECONDS).status()).isEqualTo(FlowExecution.Status.SUCCESS);
            }
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
