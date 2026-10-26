package com.agentcore.runs;

import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.StoredMessage;
import com.agentcore.support.MutableClock;
import com.agentcore.support.StubChatModel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static com.agentcore.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@Import(RunExpirationTest.ClockConfig.class)
class RunExpirationTest {

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    @Autowired
    private MutableClock clock;
    @Autowired
    private RunService runs;
    @Autowired
    private RunExpirationJob job;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private StubChatModel model;
    @Autowired
    private com.agentcore.assistants.AssistantService assistants;

    @Test
    void runWaitingTooLongExpires() {
        model.reset();
        String assistantId = assistants.create(new ObjectMapper().readTree("""
                {"model":"stub:stub-model","tools":[{"type":"function","function":{"name":"get_order_status"}}]}""")).id();
        String threadId = conversations.create();
        conversations.append(threadId, StoredMessage.user(threadId, "status?"));
        model.enqueueToolCalls(call("call_1", "get_order_status", "{}"));

        Run run = runs.create(threadId, new RunRequest(assistantId, null, null, null, null, null, null, null, null,
                Map.of(), List.of(), false));
        await().atMost(Duration.ofSeconds(5)).until(() -> runs.get(threadId, run.id()).status() == RunStatus.REQUIRES_ACTION);

        clock.advance(Duration.ofSeconds(599));
        job.expireStale();
        assertThat(runs.get(threadId, run.id()).status()).isEqualTo(RunStatus.REQUIRES_ACTION);

        clock.advance(Duration.ofSeconds(2));
        job.expireStale();
        assertThat(runs.get(threadId, run.id()).status()).isEqualTo(RunStatus.EXPIRED);
        assertThat(conversations.messages(threadId)).filteredOn(m -> m.role() == StoredMessage.Role.TOOL)
                .extracting(StoredMessage::content).containsExactly("Tool call expired.");
        assertThatThrownBy(() -> runs.submitToolOutputs(threadId, run.id(), List.of(new RunService.ToolOutput("call_1", "x"))))
                .hasMessage("Runs in status \"expired\" do not accept tool outputs.");
    }
}
