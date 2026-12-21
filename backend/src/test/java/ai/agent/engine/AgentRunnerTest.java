package ai.agent.engine;

import ai.agent.llm.CallOptions;
import ai.agent.llm.LlmGateway;
import ai.agent.llm.CancelSignal;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.MessageImage;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
import ai.agent.support.StubChatModel;
import ai.agent.tools.SystemToolExecutor;
import ai.agent.tools.ToolService;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.exception.AuthenticationException;
import dev.langchain4j.exception.InvalidRequestException;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Clock;
import java.util.List;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
class AgentRunnerTest {

    @Autowired
    private AgentRunner runner;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ToolService toolService;
    @Autowired
    private LlmGateway gateway;

    private String threadId;
    private RunConfig config;

    @BeforeEach
    void setUp() {
        model.reset();
        threadId = conversations.create();
        conversations.append(threadId, StoredMessage.user(threadId, "oi"));
        config = new RunConfig(null, null, toolService.dynamicSpecifications());
    }

    private RunOutcome run() {
        return runner.run(threadId, config, RunContext.sync());
    }

    private List<StoredMessage> history() {
        return conversations.messages(threadId);
    }

    @Test
    void sendsInstructionsHistoryAndTools() {
        model.enqueueText("Olá!");
        runner.run(threadId, new RunConfig("Seja breve.", null, config.tools()), RunContext.sync());

        List<ChatMessage> sent = model.requests().getFirst().messages();
        assertThat(((SystemMessage) sent.get(0)).text()).isEqualTo("Seja breve.");
        assertThat(((UserMessage) sent.get(1)).singleText()).isEqualTo("oi");
        assertThat(model.requests().getFirst().toolSpecifications()).extracting(ToolSpecification::name)
                .containsExactlyInAnyOrder("get_weather", "get_order_status", "list_orders", "calculate", "convert_timezone", "date_calc", "get_current_datetime");
    }

    @Test
    void reportsTheModelThatAnswered() {
        model.enqueueText("Olá!");
        assertThat(run()).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class,
                o -> assertThat(o.model()).isEqualTo(StubChatModel.MODEL_NAME));
    }

    @Test
    void callOptionsReachTheModel() {
        model.enqueueText("ok");
        runner.run(threadId, new RunConfig(null, null, config.tools(),
                new CallOptions(0.7, 0.9, null, false)), RunContext.sync());

        assertThat(model.lastRequest().parameters().temperature()).isEqualTo(0.7);
        assertThat(model.lastRequest().parameters().topP()).isEqualTo(0.9);
    }

    @Test
    void noSystemMessageWithoutInstructions() {
        model.enqueueText("Olá!");
        run();
        assertThat(model.requests().getFirst().messages().getFirst()).isInstanceOf(UserMessage.class);
    }

    @Test
    void textAnswerEndsTheRun() {
        model.enqueueText("Olá!");

        assertThat(run()).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class,
                o -> assertThat(o.text()).isEqualTo("Olá!"));
        assertThat(history().getLast().content()).isEqualTo("Olá!");
        assertThat(history().getLast().visible()).isTrue();
    }

    @Test
    void systemToolRunsOnTheServerThenTheModelIsCalledAgain() {
        model.enqueueToolCalls(call("call_1", "get_current_datetime", "{}"));
        model.enqueueText("São 14h.");

        RunOutcome outcome = run();

        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class,
                o -> assertThat(o.text()).isEqualTo("São 14h."));
        assertThat(model.requests()).hasSize(2);
        List<ChatMessage> second = model.requests().get(1).messages();
        assertThat(((AiMessage) second.get(1)).toolExecutionRequests().getFirst().name()).isEqualTo("get_current_datetime");
        assertThat(((ToolExecutionResultMessage) second.get(2)).text()).matches("\\d{4}-\\d{2}-\\d{2}T.*[+-]\\d{2}:\\d{2}");
    }

    @Test
    void onlyTheSelectedSystemToolsAreOfferedAndRun() {
        RunConfig onlyCalculate = new RunConfig(null, null, List.of(), null, SystemToolSelection.only(List.of("calculate")));
        model.enqueueToolCalls(call("call_1", "calculate", "{\"expression\":\"2+2\"}"), call("call_2", "get_current_datetime", "{}"));
        model.enqueueText("ok");

        assertThat(runner.run(threadId, onlyCalculate, RunContext.sync())).isInstanceOf(RunOutcome.MessageOutcome.class);

        assertThat(model.requests().getFirst().toolSpecifications()).extracting(ToolSpecification::name).containsExactly("calculate");
        List<ChatMessage> second = model.requests().get(1).messages();
        assertThat(((ToolExecutionResultMessage) second.get(2)).text()).isEqualTo("4");
        assertThat(((ToolExecutionResultMessage) second.get(3)).text()).isEqualTo("Unknown tool 'get_current_datetime'.");
    }

    @Test
    void unknownToolIsAnsweredAndTheLoopContinues() {
        model.enqueueToolCalls(call("call_1", "nao_existe", "{}"));
        model.enqueueText("ok");

        assertThat(run()).isInstanceOf(RunOutcome.MessageOutcome.class);
        assertThat(((ToolExecutionResultMessage) model.requests().get(1).messages().get(2)).text())
                .isEqualTo("Unknown tool 'nao_existe'.");
    }

    @Test
    void systemToolErrorIsAnsweredAndTheLoopContinues() {
        SystemToolExecutor failing = new SystemToolExecutor(Clock.systemUTC(), "UTC") {
            @Override
            public String execute(String name, String argumentsJson) {
                throw new IllegalStateException("clock unavailable");
            }
        };
        AgentRunner withFailingTool = new AgentRunner(conversations, gateway, failing, 10);
        model.enqueueToolCalls(call("call_1", "get_current_datetime", "{}"));
        model.enqueueText("ok");

        assertThat(withFailingTool.run(threadId, config, RunContext.sync())).isInstanceOf(RunOutcome.MessageOutcome.class);
        assertThat(((ToolExecutionResultMessage) model.requests().get(1).messages().get(2)).text())
                .isEqualTo("Error: clock unavailable");
    }

    @Test
    void dynamicToolStopsWithExactArguments() {
        model.enqueueToolCalls(call("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}"));

        RunOutcome outcome = run();

        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.ToolCallsOutcome.class, o ->
                assertThat(o.pending()).containsExactly(new ToolCall("call_9", "get_order_status", "{\"order_id\":\"A-1001\"}")));
        assertThat(model.requests()).hasSize(1);
    }

    @Test
    void mixedTurnRunsTheSystemToolAndReturnsTheDynamicOne() {
        model.enqueueToolCalls(call("call_a", "get_current_datetime", "{}"),
                call("call_b", "list_orders", "{\"start_time\":\"x\",\"end_time\":\"y\"}"));

        RunOutcome outcome = run();

        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.ToolCallsOutcome.class, o ->
                assertThat(o.pending()).extracting(ToolCall::name).containsExactly("list_orders"));
        assertThat(history()).filteredOn(m -> m.role() == StoredMessage.Role.TOOL)
                .extracting(StoredMessage::toolCallId).containsExactly("call_a");
    }

    @Test
    void twoToolsInOneTurnAreStoredTogether() {
        model.enqueueToolCalls(call("call_a", "get_weather", "{\"city\":\"Campinas\"}"),
                call("call_b", "get_order_status", "{\"order_id\":\"A-1\"}"));

        RunOutcome outcome = run();

        List<StoredMessage> withCalls = history().stream().filter(m -> !m.toolCalls().isEmpty()).toList();
        assertThat(withCalls).singleElement().satisfies(m -> {
            assertThat(m.toolCalls()).hasSize(2);
            assertThat(m.turnId()).isNotBlank();
        });
        assertThat(((RunOutcome.ToolCallsOutcome) outcome).pending()).hasSize(2);
    }

    @Test
    void missingToolCallIdIsGenerated() {
        model.enqueueToolCalls(call(null, "get_order_status", "{}"));

        RunOutcome.ToolCallsOutcome outcome = (RunOutcome.ToolCallsOutcome) run();

        assertThat(outcome.pending().getFirst().id()).matches("^call_[A-Za-z0-9]{24}$");
        assertThat(history().getLast().toolCalls().getFirst().id()).isEqualTo(outcome.pending().getFirst().id());
    }

    @Test
    void roundLimitStopsAfterTheModelIsCalledThreeTimes() {
        AgentRunner limited = new AgentRunner(conversations, gateway, new SystemToolExecutor(Clock.systemUTC(), "UTC"), 2);
        for (int i = 0; i < 5; i++) {
            model.enqueueToolCalls(call("call_" + i, "get_current_datetime", "{}"));
        }

        RunOutcome outcome = limited.run(threadId, config, RunContext.sync());

        assertThat(model.requests()).hasSize(3);
        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.IncompleteOutcome.class, o -> {
            assertThat(o.reason()).isEqualTo("max_tool_rounds");
            assertThat(o.text()).isEqualTo("Stopped: the tool round limit (2) was reached.");
        });
        assertThat(history().getLast().content()).isEqualTo("Stopped: the tool round limit (2) was reached.");
    }

    @Test
    void tokenUsageIsSummed() {
        model.enqueueToolCalls(new TokenUsage(4, 6), call("call_1", "get_current_datetime", "{}"));
        model.enqueueText("ok", new TokenUsage(5, 15));

        TokenUsage usage = run().usage();

        assertThat(usage.totalTokenCount()).isEqualTo(30);
        assertThat(usage.inputTokenCount()).isEqualTo(9);
        assertThat(usage.outputTokenCount()).isEqualTo(21);
    }

    @Test
    void failuresAreTypedAndDoNotLeakTheKey() {
        model.enqueueFailure(new RateLimitException("slow"));
        assertThat(run()).isInstanceOfSatisfying(RunOutcome.FailedOutcome.class,
                o -> assertThat(o.code()).isEqualTo("rate_limit_exceeded"));

        model.enqueueFailure(new TimeoutException("slow"));
        assertThat(run()).isInstanceOfSatisfying(RunOutcome.FailedOutcome.class,
                o -> assertThat(o.code()).isEqualTo("timeout"));

        model.enqueueFailure(new AuthenticationException("Incorrect API key provided: sk-secret-123"));
        assertThat(run()).isInstanceOfSatisfying(RunOutcome.FailedOutcome.class, o -> {
            assertThat(o.code()).isEqualTo("server_error");
            assertThat(o.message()).doesNotContain("sk-secret-123");
        });

        assertThat(history()).hasSize(1);
    }

    @Test
    void cancelBeforeTheCallDoesNotCallTheModel() {
        CancelSignal cancelled = new CancelSignal();
        cancelled.cancel();
        RunOutcome outcome = runner.run(threadId, config, new RunContext(null, null, cancelled, 0));

        assertThat(outcome).isInstanceOf(RunOutcome.CancelledOutcome.class);
        assertThat(model.requests()).isEmpty();
    }

    @Test
    void cancelDuringTheCallDiscardsTheAnswer() {
        CancelSignal cancel = new CancelSignal();
        CountDownLatch never = new CountDownLatch(1);
        model.enqueueBlockingText(never, "tarde demais");
        Thread.ofVirtual().start(() -> {
            await().until(() -> model.calls() == 1);
            cancel.cancel();
        });

        long start = System.nanoTime();
        RunOutcome outcome = runner.run(threadId, config, new RunContext(null, null, cancel, 0));
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
        never.countDown();

        assertThat(outcome).isInstanceOf(RunOutcome.CancelledOutcome.class);
        assertThat(model.requests()).hasSize(1);
        assertThat(history()).hasSize(1);
    }

    @Test
    void imageIsSentAgainOnTheNextTurn() {
        String id = conversations.create();
        conversations.append(id, StoredMessage.user(id, "o que é isto?", List.of(new MessageImage("image/png", "iVBORw0KGgo="))));
        model.enqueueText("Um gato.");
        runner.run(id, config, RunContext.sync());
        conversations.append(id, StoredMessage.user(id, "e a cor?"));
        model.enqueueText("Laranja.");
        runner.run(id, config, RunContext.sync());

        assertThat(conversations.messages(id).getFirst().images().getFirst().inMediaStore()).isTrue();
        List<ChatMessage> second = model.requests().get(1).messages();
        assertThat(second).hasSize(3);
        assertThat(((UserMessage) second.get(0)).contents()).hasSize(2)
                .last().isInstanceOfSatisfying(ImageContent.class, image -> {
                    assertThat(image.image().base64Data()).isEqualTo("iVBORw0KGgo=");
                    assertThat(image.image().mimeType()).isEqualTo("image/png");
                });
        assertThat(((AiMessage) second.get(1)).text()).isEqualTo("Um gato.");
        assertThat(((UserMessage) second.get(2)).singleText()).isEqualTo("e a cor?");
    }

    @Test
    void providerRefusingTheImageFailsLikeAnyProviderErrorAndKeepsTheMessage() {
        String id = conversations.create();
        conversations.append(id, StoredMessage.user(id, "o que é isto?", List.of(new MessageImage("image/png", "iVBORw0KGgo="))));
        model.enqueueFailure(new InvalidRequestException("model does not support image input"));

        assertThat(runner.run(id, config, RunContext.sync())).isInstanceOfSatisfying(RunOutcome.FailedOutcome.class, o -> {
            assertThat(o.code()).isEqualTo("server_error");
            assertThat(o.message()).doesNotContain("image input");
        });
        assertThat(conversations.messages(id)).singleElement()
                .satisfies(m -> assertThat(m.images()).hasSize(1));
    }
}
