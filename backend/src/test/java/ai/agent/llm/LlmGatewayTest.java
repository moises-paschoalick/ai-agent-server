package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.UserMessage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static ai.agent.llm.LlmTestFixtures.active;
import static ai.agent.llm.LlmTestFixtures.properties;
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

    @Test
    void toolsReachTheRequestAndParallelCallsAreLeftToTheProvider() {
        ToolSpecification tool = ToolSpecification.builder().name("get_weather").build();
        gateway.chat(null, List.of(UserMessage.from("oi")), List.of(tool), CallOptions.defaults());

        assertThat(factory.requests.getLast().toolSpecifications()).containsExactly(tool);
        assertThat(factory.options.getLast().oneToolAtATime()).isFalse();
    }

    @Test
    void oneToolAtATimeWhenTheExecutionAsks() {
        ToolSpecification tool = ToolSpecification.builder().name("get_weather").build();
        gateway.chat(null, List.of(UserMessage.from("oi")), List.of(tool), new CallOptions(null, null, null, true));

        assertThat(factory.options.getLast().oneToolAtATime()).isTrue();
    }

    @Test
    void withoutToolsNothingIsForced() {
        call(null, new CallOptions(null, null, null, true));

        assertThat(factory.requests.getLast().toolSpecifications()).isNullOrEmpty();
        assertThat(factory.options.getLast().oneToolAtATime()).isFalse();
    }
}
