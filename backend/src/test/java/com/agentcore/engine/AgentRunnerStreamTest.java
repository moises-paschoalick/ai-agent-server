package com.agentcore.engine;

import com.agentcore.audit.AuditEvent;
import com.agentcore.audit.AuditLog;
import com.agentcore.audit.AuditQuery;
import com.agentcore.llm.CancelSignal;
import com.agentcore.llm.StreamCancelledException;
import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.StoredMessage;
import com.agentcore.support.StubChatModel;
import com.agentcore.support.StubStreamingChatModel;
import com.agentcore.tools.ToolService;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.agentcore.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
        return new RunContext(null, null, () -> false, 0, deltas::add, cancel);
    }

    private void script() {
        model.enqueueToolCalls(new TokenUsage(10, 2), call("call_1", "calculate", "{\"expression\":\"2+2\"}"));
        model.enqueueText("O resultado é 4.", new TokenUsage(12, 5));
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
        assertThat(streaming.streams()).isEqualTo(2);
    }

    @Test
    void everyCallRecordsItsTimeToFirstPiece() {
        String streamed = thread();
        model.enqueueText("um dois três");
        streaming.delayBetweenPieces(40);

        runner.run(streamed, config, streamingContext(new CancelSignal()));

        AuditEvent call = audit.query(new AuditQuery(streamed, null, null, AuditEvent.LLM_CALL, null, 10)).getFirst();
        assertThat(call.ttftMs()).isNotNull().isGreaterThanOrEqualTo(30L).isLessThan(call.latencyMs());

        String plain = thread();
        model.enqueueText("sem stream");
        runner.run(plain, config, RunContext.sync());
        AuditEvent plainCall = audit.query(new AuditQuery(plain, null, null, AuditEvent.LLM_CALL, null, 10)).getFirst();
        assertThat(plainCall.ttftMs()).isEqualTo(plainCall.latencyMs());
    }

    @Test
    void aCancelledStreamLeavesNoAnswer() {
        String id = thread();
        model.enqueueText("um dois três quatro");
        streaming.delayBetweenPieces(20);
        CancelSignal cancel = new CancelSignal();

        assertThatThrownBy(() -> runner.run(id, config, new RunContext(null, null, () -> false, 0, piece -> {
            deltas.add(piece);
            cancel.cancel();
        }, cancel))).isInstanceOf(StreamCancelledException.class);

        assertThat(conversations.messages(id)).extracting(StoredMessage::role).containsExactly(StoredMessage.Role.USER);
        assertThat(audit.query(new AuditQuery(id, null, null, AuditEvent.LLM_CALL, null, 10)))
                .singleElement().extracting(AuditEvent::outcome).isEqualTo("cancelled");
    }
}
