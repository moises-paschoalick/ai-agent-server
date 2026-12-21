package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import ai.agent.llm.provider.AnthropicProviderFactory;
import ai.agent.llm.provider.GeminiProviderFactory;
import ai.agent.llm.provider.OpenAiCompatibleProviderFactory;
import ai.agent.support.FakeModelServer;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.exception.InvalidRequestException;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.output.FinishReason;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static ai.agent.support.FakeModelServer.OPENAI_DONE;
import static ai.agent.support.FakeModelServer.openAiText;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/** The streamed call of a conversation over real HTTP: stopping it, its timeout, its retries and its token limit. */
class ModelStreamHttpTest {

    private static final String REASONING = "data: {\"id\":\"c1\",\"model\":\"m\",\"choices\":[{\"index\":0,\"delta\":{\"reasoning_content\":\"hm\"},\"finish_reason\":null}]}";
    private static final String TOOL_CALL = "data: {\"id\":\"c1\",\"model\":\"m\",\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"t\",\"arguments\":\" \"}}]},\"finish_reason\":null}]}";

    private final FakeModelServer server = new FakeModelServer();
    private final List<String> deltas = new CopyOnWriteArrayList<>();

    @AfterEach
    void close() {
        server.close();
    }

    private LlmGateway gateway(String type, Duration timeout, int retries, int maxTokens) {
        AgentLlmProperties properties = new AgentLlmProperties("p:m", 0.3, timeout, retries, maxTokens,
                Map.of("p", new AgentLlmProperties.Provider(type, "key", server.url(), null, null,
                        "anthropic".equals(type) ? 8192 : null, null, null)), Map.of(), null);
        ProviderRegistry registry = new ProviderRegistry(properties,
                List.of(new OpenAiCompatibleProviderFactory(), new AnthropicProviderFactory(), new GeminiProviderFactory()));
        return new LlmGateway(new ModelRouter(registry), registry, properties);
    }

    private LlmGateway openAi(Duration timeout, int retries) {
        return gateway("openai-compatible", timeout, retries, 4096);
    }

    private LlmResult stream(LlmGateway gateway, CancelSignal cancel) {
        return gateway.stream("p:m", List.of(UserMessage.from("oi")), List.of(), CallOptions.defaults(), deltas::add, cancel);
    }

    private void cancelsWithin2Seconds(Runnable whenRunning) {
        CancelSignal cancel = new CancelSignal();
        CompletableFuture<LlmResult> call = CompletableFuture.supplyAsync(() -> stream(openAi(Duration.ofSeconds(30), 0), cancel));
        whenRunning.run();
        cancel.cancel();
        assertThatThrownBy(() -> call.get(2, TimeUnit.SECONDS)).hasCauseInstanceOf(StreamCancelledException.class);
    }

    @Test
    void cancellingBeforeTheFirstPieceDoesNotWaitForTheModel() {
        server.silence();
        cancelsWithin2Seconds(() -> await().until(() -> server.bodies().size() == 1));
        assertThat(deltas).isEmpty();
    }

    @Test
    void cancellingInTheMiddleOfTheTextClosesTheConnection() throws Exception {
        server.endless(openAiText("bla ", null));
        cancelsWithin2Seconds(() -> await().until(() -> deltas.size() > 2));
        assertThat(server.disconnected().await(2, TimeUnit.SECONDS)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {REASONING, TOOL_CALL})
    void cancellingWhileNoTextArrivesClosesTheConnection(String event) throws Exception {
        server.endless(event);
        cancelsWithin2Seconds(() -> await().pollDelay(Duration.ofMillis(300)).until(() -> server.bodies().size() == 1));
        assertThat(server.disconnected().await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(deltas).isEmpty();
    }

    @Test
    void aPassingFailureIsTriedAgain() {
        server.status(503).events(openAiText("oi", "stop"), OPENAI_DONE);
        assertThat(stream(openAi(Duration.ofSeconds(5), 2), new CancelSignal()).response().aiMessage().text()).isEqualTo("oi");
        assertThat(server.bodies()).hasSize(2);
    }

    @Test
    void retriesEnd() {
        server.status(503).status(503).events(openAiText("oi", "stop"), OPENAI_DONE);
        assertThatThrownBy(() -> stream(openAi(Duration.ofSeconds(5), 1), new CancelSignal())).isInstanceOf(RuntimeException.class);
        assertThat(server.bodies()).hasSize(2);
    }

    @Test
    void aRefusedRequestIsNotTriedAgain() {
        server.status(400);
        assertThatThrownBy(() -> stream(openAi(Duration.ofSeconds(5), 2), new CancelSignal())).isInstanceOf(InvalidRequestException.class);
        assertThat(server.bodies()).hasSize(1);
    }

    @Test
    void aFailureAfterTheFirstPieceIsNotTriedAgain() {
        server.stall(openAiText("um ", null));
        assertThatThrownBy(() -> stream(openAi(Duration.ofSeconds(1), 2), new CancelSignal())).isInstanceOf(TimeoutException.class);
        assertThat(server.bodies()).hasSize(1);
        assertThat(deltas).containsExactly("um ");
    }

    @Test
    void cancellingWhileWaitingToTryAgainStopsTheRetries() {
        server.status(503).status(503).status(503).status(503).status(503).status(503);
        CancelSignal cancel = new CancelSignal();
        CompletableFuture<LlmResult> call = CompletableFuture.supplyAsync(() -> stream(openAi(Duration.ofSeconds(5), 5), cancel));
        await().until(() -> server.bodies().size() == 3);
        cancel.cancel();
        assertThatThrownBy(() -> call.get(1, TimeUnit.SECONDS)).hasCauseInstanceOf(StreamCancelledException.class);
        assertThat(server.bodies()).hasSize(3);
    }

    @Test
    void aServerThatSendsNothingTimesOut() {
        server.silence().stall();
        LlmGateway gateway = openAi(Duration.ofSeconds(1), 0);
        long start = System.nanoTime();
        assertThatThrownBy(() -> stream(gateway, new CancelSignal())).isInstanceOf(TimeoutException.class);
        // Headers and then silence: the HTTP client's own timeout no longer applies
        assertThatThrownBy(() -> stream(gateway, new CancelSignal())).isInstanceOf(TimeoutException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
    }

    private JsonNode body(String type, int maxTokens, boolean conversation) {
        server.status(400);
        LlmGateway gateway = gateway(type, Duration.ofSeconds(5), 0, maxTokens);
        assertThatThrownBy(() -> {
            if (conversation) {
                // Two user messages in a row, as after a stopped answer
                gateway.stream("p:m", List.of(UserMessage.from("um"), UserMessage.from("dois")), List.of(),
                        CallOptions.defaults(), deltas::add, new CancelSignal());
            } else {
                gateway.chat("p:m", List.of(UserMessage.from("oi")), CallOptions.defaults());
            }
        }).isInstanceOf(InvalidRequestException.class);
        return JsonMapper.builder().build().readTree(server.bodies().getLast());
    }

    @Test
    void everyProviderTypeGetsTheLimitOfConversations() {
        assertThat(body("openai-compatible", 4096, true).path("max_tokens").asInt()).isEqualTo(4096);
        assertThat(body("anthropic", 4096, true).path("max_tokens").asInt()).isEqualTo(4096);
        assertThat(body("gemini", 4096, true).path("generationConfig").path("maxOutputTokens").asInt()).isEqualTo(4096);
    }

    @Test
    void withoutTheLimitTheOneOfTheProviderIsUsed() {
        assertThat(body("openai-compatible", 0, true).has("max_tokens")).isFalse();
        assertThat(body("anthropic", 0, true).path("max_tokens").asInt()).isEqualTo(8192);
        assertThat(body("gemini", 0, true).path("generationConfig").has("maxOutputTokens")).isFalse();
    }

    @Test
    void otherCallsDoNotGetTheLimitOfConversations() {
        assertThat(body("anthropic", 4096, false).path("max_tokens").asInt()).isEqualTo(8192);
        assertThat(body("openai-compatible", 4096, false).has("max_tokens")).isFalse();
    }

    @Test
    void twoUserMessagesInARowReachEveryProviderType() {
        for (String type : List.of("openai-compatible", "anthropic", "gemini")) {
            assertThat(body(type, 4096, true).toString()).contains("um").contains("dois");
        }
    }

    @Test
    void theLimitReachedIsReportedByEveryProviderType() {
        server.events(openAiText("cortado", "length"), OPENAI_DONE);
        assertCut("openai-compatible");
        server.events(
                "event: message_start\ndata: {\"type\":\"message_start\",\"message\":{\"id\":\"m1\",\"type\":\"message\",\"role\":\"assistant\",\"model\":\"m\",\"content\":[],\"usage\":{\"input_tokens\":1,\"output_tokens\":1}}}",
                "event: content_block_start\ndata: {\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"text\",\"text\":\"\"}}",
                "event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\"cortado\"}}",
                "event: content_block_stop\ndata: {\"type\":\"content_block_stop\",\"index\":0}",
                "event: message_delta\ndata: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"max_tokens\"},\"usage\":{\"output_tokens\":5}}",
                "event: message_stop\ndata: {\"type\":\"message_stop\"}");
        assertCut("anthropic");
        server.events("data: {\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":\"cortado\"}]},\"finishReason\":\"MAX_TOKENS\",\"index\":0}],\"usageMetadata\":{\"promptTokenCount\":1,\"candidatesTokenCount\":5,\"totalTokenCount\":6},\"modelVersion\":\"m\"}");
        assertCut("gemini");
    }

    private void assertCut(String type) {
        LlmResult result = stream(gateway(type, Duration.ofSeconds(5), 0, 4096), new CancelSignal());
        AiMessage message = result.response().aiMessage();
        assertThat(message.text()).as(type).isEqualTo("cortado");
        assertThat(result.response().finishReason()).as(type).isEqualTo(FinishReason.LENGTH);
    }
}
