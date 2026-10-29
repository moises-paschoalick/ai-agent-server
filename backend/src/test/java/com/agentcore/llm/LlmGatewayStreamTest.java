package com.agentcore.llm;

import com.agentcore.support.StubChatModel;
import com.agentcore.support.StubStreamingChatModel;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.exception.RateLimitException;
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
import static org.awaitility.Awaitility.await;

@SpringBootTest
class LlmGatewayStreamTest {

    @Autowired
    private LlmGateway gateway;
    @Autowired
    private StubChatModel model;
    @Autowired
    private StubStreamingChatModel streaming;

    private final List<String> deltas = new CopyOnWriteArrayList<>();

    @BeforeEach
    void reset() {
        model.reset();
    }

    private LlmResult stream(CancelSignal cancel) {
        return gateway.stream("stub:stub-model", List.of(UserMessage.from("oi")), List.of(), CallOptions.defaults(), deltas::add, cancel);
    }

    @Test
    void piecesArriveInOrderAndTheResultIsTheSameAsWithoutStreaming() {
        model.enqueueText("Olá mundo do stream", new TokenUsage(5, 3));

        LlmResult result = stream(new CancelSignal());

        assertThat(deltas).containsExactly("Olá ", "mundo ", "do ", "stream");
        assertThat(result.response().aiMessage().text()).isEqualTo("Olá mundo do stream");
        assertThat(result.response().tokenUsage().totalTokenCount()).isEqualTo(8);
        assertThat(result.providerId()).isEqualTo("stub");
        assertThat(result.modelName()).isEqualTo("stub-model");
        assertThat(model.lastRequest().messages()).hasSize(1);
    }

    @Test
    void toolCallsComeCompleteAtTheEnd() {
        model.enqueueToolCalls(call("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}"));

        LlmResult result = stream(new CancelSignal());

        assertThat(deltas).isEmpty();
        assertThat(result.response().aiMessage().toolExecutionRequests()).singleElement()
                .satisfies(r -> assertThat(r.arguments()).isEqualTo("{\"order_id\":\"A-1001\"}"));
    }

    @Test
    void providerErrorsAreThrownAsWithoutStreaming() {
        model.enqueueFailure(new RateLimitException("slow down"));
        assertThatThrownBy(() -> stream(new CancelSignal())).isInstanceOf(RateLimitException.class);

        model.enqueueText("um dois três");
        streaming.failAfterPieces(1, new RateLimitException("slow down"));
        assertThatThrownBy(() -> stream(new CancelSignal())).isInstanceOf(RateLimitException.class);
        assertThat(deltas).containsExactly("um ");
    }

    @Test
    void cancellingStopsTheGeneration() {
        model.enqueueText("um dois três quatro cinco");
        streaming.delayBetweenPieces(30);
        CancelSignal cancel = new CancelSignal();

        assertThatThrownBy(() -> gateway.stream("stub:stub-model", List.of(UserMessage.from("oi")), List.of(),
                CallOptions.defaults(), piece -> {
                    deltas.add(piece);
                    cancel.cancel();
                }, cancel)).isInstanceOf(StreamCancelledException.class);

        await().until(() -> streaming.cancelled() == 1);
        assertThat(deltas).containsExactly("um ");
    }

    @Test
    void aReaderThatFailsCancelsTheGeneration() {
        model.enqueueText("um dois três");
        CancelSignal cancel = new CancelSignal();

        assertThatThrownBy(() -> gateway.stream("stub:stub-model", List.of(UserMessage.from("oi")), List.of(),
                CallOptions.defaults(), piece -> {
                    throw new IllegalStateException("client gone");
                }, cancel)).isInstanceOf(StreamCancelledException.class);

        assertThat(cancel.isCancelled()).isTrue();
        await().until(() -> streaming.cancelled() == 1);
    }
}
