package ai.agent.llm;

import ai.agent.errors.ValidationException;
import dev.langchain4j.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;


import static org.assertj.core.api.Assertions.assertThat;

class ToolSupportTest {

    private final ToolSupport support = new ToolSupport(
            model -> switch (model) {
                case "fast" -> new ResolvedModel("openrouter", "x/no-tools", null);
                case "bad" -> throw new ValidationException("unknown");
                default -> new ResolvedModel("openrouter", model.substring(model.indexOf(':') + 1), null);
            },
            (provider, name) -> switch (name) {
                case "x/no-tools" -> new DiscoveredModel(name, null, null, 0, true, null, null, false);
                case "x/tools" -> new DiscoveredModel(name, null, null, 0, true, null, null, true);
                default -> null;
            });

    @Test
    void readsTheDiscoveryThroughAliases() {
        assertThat(support.refusesTools("openrouter:x/no-tools")).isTrue();
        assertThat(support.refusesTools("fast")).isTrue();
        assertThat(support.refusesTools("openrouter:x/tools")).isFalse();
        assertThat(support.refusesTools("openrouter:x/unknown")).isFalse();
        assertThat(support.refusesTools("bad")).isFalse();
    }

    @Test
    void remembersARefusalSeenFromTheProvider() {
        support.markRefused("openrouter:x/tools");

        assertThat(support.refusesTools("openrouter:x/tools")).isTrue();
        assertThat(ToolSupport.none().refusesTools("openrouter:x/tools")).isFalse();
    }

    @Test
    void recognisesTheProviderRefusal() {
        assertThat(ToolSupport.isRefusal(new InvalidRequestException(
                "Unable to submit request because the model does not support function calling."))).isTrue();
        assertThat(ToolSupport.isRefusal(new RuntimeException("wrap",
                new InvalidRequestException("Tool use is not supported for this model")))).isTrue();
        assertThat(ToolSupport.isRefusal(new InvalidRequestException("On this model, function tools conflict with the default "
                + "'reasoning_effort' in Chat Completions."))).isTrue();
        assertThat(ToolSupport.isRefusal(new InvalidRequestException("nope/x is not a valid model ID"))).isFalse();
        assertThat(ToolSupport.isRefusal(new InvalidRequestException((String) null))).isFalse();
    }
}
