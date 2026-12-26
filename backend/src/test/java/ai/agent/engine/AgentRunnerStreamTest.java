package ai.agent.engine;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditQuery;
import ai.agent.llm.CancelSignal;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.support.StubChatModel;
import ai.agent.support.StubStreamingChatModel;
import ai.agent.tools.ToolService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
class AgentRunnerStreamTest {

    @Autowired
    private AgentRunner runner;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private StubChatModel model;
    @Autowired
    private StubStreamingChatModel streaming;
    @Autowired
    private ToolService toolService;
    @Autowired
    private AuditLog audit;

    private RunConfig config;
    private final List<String> deltas = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() {
        model.reset();
        config = new RunConfig(null, null, toolService.dynamicSpecifications());
    }

    private String thread() {
        String id = conversations.create();
        conversations.append(id, StoredMessage.user(id, "quanto é 2+2?"));
        return id;
    }

    private RunContext streamingContext(CancelSignal cancel) {
        return new RunContext(null, null, cancel, 0, deltas::add);
    }

    private void script() {
        model.enqueueToolCalls(new TokenUsage(10, 2), call("call_1", "calculate", "{\"expression\":\"2+2\"}"));
        model.enqueueText("O resultado é 4.", new TokenUsage(12, 5));
    }

    @Test
    void theModelDoesNotSeeAStoppedAnswer() {
        String id = thread();
        conversations.append(id, StoredMessage.assistantText(id, "Era uma vez", null, null).incomplete(StoredMessage.RUN_CANCELLED));
        conversations.append(id, StoredMessage.user(id, "e agora?"));
        model.enqueueText("ok");

        runner.run(id, config, RunContext.sync());

        assertThat(model.lastRequest().messages().toString()).contains("quanto é 2+2?", "e agora?").doesNotContain("Era uma vez");
    }

    private static ChatResponse cut(AiMessage message) {
        return ChatResponse.builder().aiMessage(message).modelName("stub-model").finishReason(FinishReason.LENGTH)
                .tokenUsage(new TokenUsage(3, 4096)).build();
    }

    @Test
    void anAnswerCutByTheTokenLimitIsIncompleteAndStaysInTheContext() {
        String id = thread();
        model.enqueue(cut(AiMessage.from("Um texto que")));

        RunOutcome outcome = runner.run(id, config, RunContext.sync());

        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.IncompleteOutcome.class, o -> {
            assertThat(o.reason()).isEqualTo("max_completion_tokens");
            assertThat(o.text()).isEqualTo("Um texto que");
            assertThat(o.usage().outputTokenCount()).isEqualTo(4096);
        });
        assertThat(conversations.messages(id).getLast().incompleteReason()).isEqualTo("max_completion_tokens");

        model.enqueueText("ok");
        runner.run(id, config, RunContext.sync());
        assertThat(model.lastRequest().messages().toString()).contains("Um texto que");
    }

    @Test
    void theLimitSpentOnReasoningLeavesNoEmptyMessage() {
        String id = thread();
        model.enqueue(cut(AiMessage.from("")));

        RunOutcome outcome = runner.run(id, config, RunContext.sync());

        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.IncompleteOutcome.class,
                o -> assertThat(o.reason()).isEqualTo("max_completion_tokens"));
        assertThat(conversations.messages(id)).hasSize(1);
    }

    @Test
    void aToolAskedForInACutAnswerIsNotRun() {
        String id = thread();
        model.enqueue(cut(AiMessage.from(List.of(call("call_1", "calculate", "{\"expression\":\"2+")))));

        RunOutcome outcome = runner.run(id, config, RunContext.sync());

        assertThat(outcome).isInstanceOf(RunOutcome.IncompleteOutcome.class);
        assertThat(model.calls()).isEqualTo(1);
        assertThat(conversations.messages(id)).hasSize(1);
    }

    /** What is stored, without ids and times (they differ between two runs by construction). */
    private static List<String> shape(List<StoredMessage> history) {
        return history.stream().map(m -> m.role() + "|" + m.content() + "|" + m.toolCalls().stream()
                .map(c -> c.name() + c.argumentsJson()).toList() + "|" + m.toolName()).toList();
    }

    @Test
    void streamingStoresTheSameHistoryAndSendsTheTextOfEveryCall() {
        String plain = thread();
        script();
        RunOutcome withoutStream = runner.run(plain, config, RunContext.sync());

        String streamed = thread();
        script();
        RunOutcome withStream = runner.run(streamed, config, streamingContext(new CancelSignal()));

        assertThat(withStream).isInstanceOf(RunOutcome.MessageOutcome.class);
        assertThat(((RunOutcome.MessageOutcome) withStream).text()).isEqualTo(((RunOutcome.MessageOutcome) withoutStream).text());
        assertThat(((RunOutcome.MessageOutcome) withStream).usage()).isEqualTo(((RunOutcome.MessageOutcome) withoutStream).usage());
        assertThat(shape(conversations.messages(streamed))).isEqualTo(shape(conversations.messages(plain)));
        assertThat(String.join("", deltas)).isEqualTo("O resultado é 4.");
        // Without a listener the model streams too: only so can the call be stopped
        assertThat(streaming.streams()).isEqualTo(4);
    }

    @Test
    void everyCallRecordsItsTimeToFirstPiece() {
        String streamed = thread();
        model.enqueueText("um dois três");
        streaming.delayBetweenPieces(40);

        runner.run(streamed, config, streamingContext(new CancelSignal()));

        AuditEvent call = audit.query(new AuditQuery(streamed, null, null, AuditEvent.LLM_CALL, null, 10)).getFirst();
        assertThat(call.ttftMs()).isNotNull().isGreaterThanOrEqualTo(30L).isLessThan(call.latencyMs());

        // Without a listener (a /v1 run) the model streams too, and the first piece is timed the same
        String plain = thread();
        model.enqueueText("sem ouvinte aqui");
        streaming.delayBetweenPieces(40);
        runner.run(plain, config, RunContext.sync());
        AuditEvent plainCall = audit.query(new AuditQuery(plain, null, null, AuditEvent.LLM_CALL, null, 10)).getFirst();
        assertThat(plainCall.ttftMs()).isNotNull().isGreaterThanOrEqualTo(30L).isLessThan(plainCall.latencyMs());
    }

    @Test
    void aCancelledStreamKeepsWhatWasWritten() {
        String id = thread();
        model.enqueueText("um dois três quatro");
        streaming.delayBetweenPieces(20);
        CancelSignal cancel = new CancelSignal();

        RunOutcome outcome = runner.run(id, config, new RunContext("run_1", "asst_1", cancel, 0, piece -> {
            deltas.add(piece);
            if (deltas.size() == 2) {
                cancel.cancel();
            }
        }));

        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.CancelledOutcome.class, o -> assertThat(o.text()).isEqualTo("um dois "));
        assertThat(conversations.messages(id)).last().satisfies(m -> {
            assertThat(m.content()).isEqualTo("um dois ");
            assertThat(m.interrupted()).isTrue();
            assertThat(m.runId()).isEqualTo("run_1");
            assertThat(m.assistantId()).isEqualTo("asst_1");
        });
        await().until(() -> streaming.cancelled() == 1);
        assertThat(audit.query(new AuditQuery(id, null, null, AuditEvent.LLM_CALL, null, 10)))
                .singleElement().extracting(AuditEvent::outcome).isEqualTo("cancelled");
    }
}
