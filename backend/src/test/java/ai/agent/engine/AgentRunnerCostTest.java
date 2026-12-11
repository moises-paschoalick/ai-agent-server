package ai.agent.engine;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditQuery;
import ai.agent.llm.ModelDiscovery;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.support.StubChatModel;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** "stub:stub-model" costs 0.1 (input) and 0.4 (output) per 1M tokens; "stub:discovered-chat" has no price. */
@SpringBootTest
class AgentRunnerCostTest {

    @Autowired
    private AgentRunner runner;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ModelDiscovery discovery;
    @Autowired
    private AuditLog audit;

    private String threadId;

    @BeforeEach
    void setUp() {
        model.reset();
        discovery.models();
        threadId = conversations.create();
        conversations.append(threadId, StoredMessage.user(threadId, "que horas são?"));
    }

    private RunOutcome run(String modelId) {
        return runner.run(threadId, new RunConfig(null, modelId, List.of()), RunContext.sync());
    }

    private List<AuditEvent> calls() {
        return audit.query(new AuditQuery(threadId, null, null, AuditEvent.LLM_CALL, null, 50));
    }

    @Test
    void eachCallIsPricedAndTheTurnSumsThem() {
        model.enqueueToolCalls(new TokenUsage(4, 6),
                ToolExecutionRequest.builder().id("call_1").name("get_current_datetime").arguments("{}").build());
        model.enqueueText("ok", new TokenUsage(5, 15));

        RunOutcome outcome = run("stub:stub-model");

        // 4 × 0.1 + 6 × 0.4 = 2.8 and 5 × 0.1 + 15 × 0.4 = 6.5, per 1M tokens
        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class,
                o -> assertThat(o.costUsd()).isEqualByComparingTo("0.0000093"));
        assertThat(calls()).extracting(AuditEvent::costUsd).usingComparatorForType(java.math.BigDecimal::compareTo,
                java.math.BigDecimal.class).containsExactly(new java.math.BigDecimal("0.0000065"),
                new java.math.BigDecimal("0.0000028"));
        assertThat(calls().getFirst().outputCostUsd()).isEqualByComparingTo("0.000006");
    }

    @Test
    void aModelWithoutPriceHasAnUnknownCost() {
        model.enqueueText("ok", new TokenUsage(5, 15));

        RunOutcome outcome = run("stub:discovered-chat");

        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class, o -> assertThat(o.costUsd()).isNull());
        assertThat(calls().getFirst().costUsd()).isNull();
        assertThat(calls().getFirst().totalTokens()).isEqualTo(20);
    }
}
