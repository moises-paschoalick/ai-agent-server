package ai.agent.engine;

import ai.agent.llm.ModelDiscovery;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.support.StubChatModel;
import ai.agent.tools.ToolService;
import dev.langchain4j.exception.InvalidRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Models that take no tools: "stub:discovered-chat" is discovered without tool support. */
@SpringBootTest
class AgentRunnerToolSupportTest {

    private static final String REFUSAL = "Unable to submit request because the model does not support function calling.";

    @Autowired
    private AgentRunner runner;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ToolService toolService;
    @Autowired
    private ModelDiscovery discovery;

    private String threadId;

    @BeforeEach
    void setUp() {
        model.reset();
        discovery.models();
        threadId = conversations.create();
        conversations.append(threadId, StoredMessage.user(threadId, "oi"));
    }

    private RunOutcome run(String model, boolean declaredTools) {
        return runner.run(threadId, new RunConfig(null, model,
                declaredTools ? toolService.dynamicSpecifications() : List.of()), RunContext.sync());
    }

    @Test
    void discoveredWithoutToolsGetsNoSystemTools() {
        model.enqueueText("Olá!");

        assertThat(run("stub:discovered-chat", false)).isInstanceOf(RunOutcome.MessageOutcome.class);
        assertThat(model.lastRequest().toolSpecifications()).isEmpty();
    }

    @Test
    void declaredToolsFailWithoutCallingTheModel() {
        assertThat(run("stub:discovered-chat", true)).isInstanceOfSatisfying(RunOutcome.FailedOutcome.class, o -> {
            assertThat(o.code()).isEqualTo("tools_not_supported");
            assertThat(o.message()).isEqualTo(
                    "This model does not support tools. Remove the assistant's tools or choose another model.");
        });
        assertThat(model.calls()).isZero();
    }

    @Test
    void providerRefusalIsRememberedAndRetriedWithoutTools() {
        model.enqueueFailure(new InvalidRequestException(REFUSAL));
        model.enqueueText("Olá!");

        assertThat(run("stub:says-it-takes-tools", false)).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class,
                o -> assertThat(o.text()).isEqualTo("Olá!"));
        assertThat(model.requests()).hasSize(2);
        assertThat(model.requests().getFirst().toolSpecifications()).isNotEmpty();
        assertThat(model.lastRequest().toolSpecifications()).isEmpty();

        model.enqueueText("De novo.");
        run("stub:says-it-takes-tools", false);
        assertThat(model.lastRequest().toolSpecifications()).isEmpty();
        assertThat(run("stub:says-it-takes-tools", true)).isInstanceOfSatisfying(RunOutcome.FailedOutcome.class,
                o -> assertThat(o.code()).isEqualTo("tools_not_supported"));
    }

    @Test
    void providerRefusalWithDeclaredToolsFails() {
        model.enqueueFailure(new InvalidRequestException(REFUSAL));

        assertThat(run("stub:refuses-with-declared", true)).isInstanceOfSatisfying(RunOutcome.FailedOutcome.class,
                o -> assertThat(o.code()).isEqualTo("tools_not_supported"));
        assertThat(model.calls()).isEqualTo(1);
    }

    @Test
    void mapsToABadRequest() {
        assertThat(LlmFailures.toApiException(LlmFailures.toolsNotSupported(null)))
                .satisfies(e -> {
                    assertThat(e.getStatus().value()).isEqualTo(400);
                    assertThat(e.getCode()).isEqualTo("tools_not_supported");
                });
    }
}
