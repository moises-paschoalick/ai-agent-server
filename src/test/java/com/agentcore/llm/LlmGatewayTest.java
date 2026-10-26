package com.agentcore.llm;

import com.agentcore.configuration.AgentLlmProperties;
import dev.langchain4j.data.message.UserMessage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.agentcore.llm.LlmTestFixtures.active;
import static com.agentcore.llm.LlmTestFixtures.properties;
import static org.assertj.core.api.Assertions.assertThat;

class LlmGatewayTest {

    private final LlmTestFixtures.RecordingFactory factory = new LlmTestFixtures.RecordingFactory();
    private final LlmGateway gateway;

    LlmGatewayTest() {
        AgentLlmProperties properties = properties("main:m1",
                Map.of("main", active("fake"), "other", active("fake")),
                Map.of("creative", new AgentLlmProperties.Alias("other:m2", 0.9)));
        ProviderRegistry registry = new ProviderRegistry(properties, List.of(factory));
        gateway = new LlmGateway(new ModelRouter(registry), registry, properties);
    }

    private LlmResult call(String model, CallOptions options) {
        return gateway.chat(model, List.of(UserMessage.from("oi")), options);
    }

    @Test
    void reachesTheResolvedProviderWithItsParameters() {
        LlmResult result = call("other:m9", CallOptions.defaults());

        assertThat(result.providerId()).isEqualTo("other");
        assertThat(result.modelName()).isEqualTo("m9");
        assertThat(result.response().aiMessage().text()).isEqualTo("ok");
        assertThat(factory.requestedModels).containsExactly("other:m9");
        assertThat(factory.requests.getLast().messages()).hasSize(1);
    }

    @Test
    void temperaturePrecedenceIsCallThenAliasThenGlobal() {
        call(null, CallOptions.defaults());
        assertThat(factory.requests.getLast().parameters().temperature()).isEqualTo(0.3);

        call("creative", CallOptions.defaults());
        assertThat(factory.requests.getLast().parameters().temperature()).isEqualTo(0.9);

        call("creative", CallOptions.defaults().withTemperature(0.1));
        assertThat(factory.requests.getLast().parameters().temperature()).isEqualTo(0.1);
    }
}
