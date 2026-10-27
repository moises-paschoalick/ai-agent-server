package com.agentcore.support;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StubChatModelTest {

    private static ChatRequest request(String text) {
        return ChatRequest.builder().messages(UserMessage.from(text)).build();
    }

    @Test
    void servesTheScriptInOrderThenTheDefault() {
        StubChatModel model = new StubChatModel();
        model.enqueueText("um");
        model.enqueueToolCalls(StubChatModel.call("c1", "get_weather", "{}"));
        model.enqueueFailure(new IllegalStateException("boom"));

        assertThat(model.chat(request("a")).aiMessage().text()).isEqualTo("um");
        assertThat(model.chat(request("b")).aiMessage().toolExecutionRequests()).hasSize(1);
        assertThatThrownBy(() -> model.chat(request("c"))).hasMessage("boom");
        assertThat(model.chat(request("d")).aiMessage().text()).isEqualTo("stub joke");

        assertThat(model.requests()).hasSize(4);
        assertThat(((UserMessage) model.requests().get(2).messages().getFirst()).singleText()).isEqualTo("c");
    }
}
