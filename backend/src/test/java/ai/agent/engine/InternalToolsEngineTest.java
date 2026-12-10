package ai.agent.engine;

import ai.agent.audit.AuditLog;
import ai.agent.llm.LlmGateway;
import ai.agent.media.MediaResolver;
import ai.agent.media.MediaStore;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.MessageImage;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
import ai.agent.support.StubChatModel;
import ai.agent.support.StubImageModel;
import ai.agent.tools.SystemToolExecutor;
import ai.agent.tools.internal.InternalToolExecutor;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.exception.InvalidRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "test.image.stub=true")
class InternalToolsEngineTest {

    @Autowired
    private AgentRunner runner;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private StubChatModel model;
    @Autowired
    private StubImageModel images;
    @Autowired
    private MediaStore media;
    @Autowired
    private LlmGateway gateway;
    @Autowired
    private SystemToolExecutor systemTools;
    @Autowired
    private InternalToolExecutor internalTools;
    @Autowired
    private MediaResolver resolver;

    private String threadId;
    private final RunConfig withImages = new RunConfig(null, null, List.of(ToolSpecification.builder()
            .name("get_order_status").build()), null, null, InternalToolSelection.all());

    @BeforeEach
    void setUp() {
        model.reset();
        images.reset();
        threadId = conversations.create();
        conversations.append(threadId, StoredMessage.user(threadId, "desenhe um gato"));
    }

    private List<StoredMessage> history() {
        return conversations.messages(threadId);
    }

    private static List<String> toolNames(int request, StubChatModel model) {
        return model.requests().get(request).toolSpecifications().stream().map(ToolSpecification::name).toList();
    }

    @Test
    void imageThenTextAttachesTheImageToTheAnswer() {
        model.enqueueToolCalls(call("call_1", "generate_image", "{\"prompt\":\"an orange cat\"}"));
        model.enqueueText("Aqui está o gato.");

        RunOutcome outcome = runner.run(threadId, withImages, RunContext.sync());

        assertThat(toolNames(0, model)).contains("generate_image");
        assertThat(images.prompts()).containsExactly("an orange cat");
        StoredMessage result = history().get(2);
        assertThat(result.role()).isEqualTo(StoredMessage.Role.TOOL);
        assertThat(result.content()).contains("med_").doesNotContain("iVBOR");
        assertThat(result.images()).singleElement().satisfies(i -> assertThat(i.inMediaStore()).isTrue());
        StoredMessage answer = history().getLast();
        assertThat(answer.content()).isEqualTo("Aqui está o gato.");
        assertThat(answer.images()).isEqualTo(result.images());
        assertThat(media.find(answer.images().getFirst().mediaId()))
                .hasValueSatisfying(c -> assertThat(c.bytes()).isEqualTo(StubImageModel.PNG));
        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class,
                o -> assertThat(o.images()).isEqualTo(answer.images()));
        assertThat(history().getFirst().images()).isEmpty();
    }

    @Test
    void notOfferedWithoutTheSelection() {
        model.enqueueText("Não posso desenhar.");

        runner.run(threadId, new RunConfig(null, null, List.of()), RunContext.sync());

        assertThat(toolNames(0, model)).doesNotContain("generate_image");
    }

    @Test
    void internalAndClientToolInTheSameTurn() {
        model.enqueueToolCalls(call("call_1", "generate_image", "{\"prompt\":\"cat\"}"),
                call("call_2", "get_order_status", "{}"));

        RunOutcome outcome = runner.run(threadId, withImages, RunContext.sync());

        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.ToolCallsOutcome.class,
                o -> assertThat(o.pending()).extracting(ToolCall::name).containsExactly("get_order_status"));
        assertThat(history()).filteredOn(m -> m.role() == StoredMessage.Role.TOOL).singleElement()
                .satisfies(m -> assertThat(m.toolName()).isEqualTo("generate_image"));

        // the answer after the client tool still carries the image generated before it
        conversations.appendToolResult(threadId, new ToolCall("call_2", "get_order_status", "{}"), "shipped");
        model.enqueueText("Pedido enviado, e aqui o gato.");
        RunOutcome resumed = runner.run(threadId, withImages, RunContext.sync());

        assertThat(resumed).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class, o -> assertThat(o.images()).hasSize(1));
        assertThat(history().getLast().images()).hasSize(1);
    }

    @Test
    void failureIsTextAndTheRunGoesOn() {
        images.failNext(new InvalidRequestException("rejected: secret prompt"));
        model.enqueueToolCalls(call("call_1", "generate_image", "{\"prompt\":\"x\"}"));
        model.enqueueText("Não consegui gerar a imagem.");

        RunOutcome outcome = runner.run(threadId, withImages, RunContext.sync());

        assertThat(history().get(2).content()).startsWith("Error:").doesNotContain("secret");
        assertThat(history().get(2).images()).isEmpty();
        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class, o -> {
            assertThat(o.text()).isEqualTo("Não consegui gerar a imagem.");
            assertThat(o.images()).isEmpty();
        });
    }

    @Test
    void limitPerUserMessageAcrossCalls() {
        model.enqueueToolCalls(call("c1", "generate_image", "{\"prompt\":\"a\"}"), call("c2", "generate_image", "{\"prompt\":\"b\"}"),
                call("c3", "generate_image", "{\"prompt\":\"c\"}"));
        model.enqueueText("Duas imagens.");

        RunOutcome outcome = runner.run(threadId, withImages, RunContext.sync());

        assertThat(images.prompts()).containsExactly("a", "b");
        assertThat(history().get(4).content()).contains("limit of 2");
        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class, o -> assertThat(o.images()).hasSize(2));

        // a new user message starts a new count
        conversations.append(threadId, StoredMessage.user(threadId, "mais uma"));
        model.enqueueToolCalls(call("c4", "generate_image", "{\"prompt\":\"d\"}"));
        model.enqueueText("Mais uma.");
        runner.run(threadId, withImages, RunContext.sync());
        assertThat(images.prompts()).containsExactly("a", "b", "d");
    }

    @Test
    void nextTurnSendsThePreviousAnswerAsTextOnly() {
        model.enqueueToolCalls(call("call_1", "generate_image", "{\"prompt\":\"cat\"}"));
        model.enqueueText("Pronto.");
        runner.run(threadId, withImages, RunContext.sync());
        conversations.append(threadId, StoredMessage.user(threadId, "obrigado"));
        model.enqueueText("De nada.");

        runner.run(threadId, withImages, RunContext.sync());

        List<ChatMessage> sent = model.lastRequest().messages();
        assertThat(sent).filteredOn(AiMessage.class::isInstance).map(AiMessage.class::cast)
                .filteredOn(m -> !m.hasToolExecutionRequests()).singleElement()
                .satisfies(m -> assertThat(m.text()).isEqualTo("Pronto."));
    }

    @Test
    void internalToolRoundsCountInTheRoundLimit() {
        AgentRunner limited = new AgentRunner(conversations, gateway, systemTools, 1, AuditLog.discarding(), resolver,
                internalTools, media, ai.agent.llm.ToolSupport.none());
        model.enqueueToolCalls(call("c1", "generate_image", "{\"prompt\":\"a\"}"));
        model.enqueueToolCalls(call("c2", "generate_image", "{\"prompt\":\"b\"}"));

        RunOutcome outcome = limited.run(threadId, withImages, RunContext.sync());

        assertThat(outcome).isInstanceOf(RunOutcome.IncompleteOutcome.class);
        assertThat(history().getLast().images()).isEmpty();
    }

    @Test
    void imagesOfToolResultsAreNeverSentToTheModel() {
        model.enqueueToolCalls(call("call_1", "generate_image", "{\"prompt\":\"cat\"}"));
        model.enqueueText("Pronto.");

        runner.run(threadId, withImages, RunContext.sync());

        assertThat(model.lastRequest().messages()).filteredOn(m -> m instanceof dev.langchain4j.data.message.UserMessage u
                && u.contents().stream().anyMatch(c -> c instanceof dev.langchain4j.data.message.ImageContent)).isEmpty();
        assertThat(history().get(2).images()).extracting(MessageImage::mimeType).containsExactly("image/png");
    }
}
