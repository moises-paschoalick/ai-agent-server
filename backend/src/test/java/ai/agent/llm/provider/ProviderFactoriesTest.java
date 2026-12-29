package ai.agent.llm.provider;

import ai.agent.llm.CallOptions;
import ai.agent.llm.LlmProvider;
import ai.agent.llm.ProviderSettings;
import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.anthropic.AnthropicChatRequestParameters;
import dev.langchain4j.model.anthropic.AnthropicStreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiStreamingChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiChatRequestParameters;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderFactoriesTest {

    private static final ProviderSettings SETTINGS =
            new ProviderSettings("test-key", null, Duration.ofSeconds(5), 0, 256);
    private static final CallOptions ONE_TOOL = new CallOptions(0.7, 0.9, 100, true);

    @Test
    void openAiCompatibleBuildsCachedClientsWithoutNetwork() {
        LlmProvider provider = new OpenAiCompatibleProviderFactory()
                .create("openrouter", new ProviderSettings("k", "https://openrouter.ai/api/v1", Duration.ofSeconds(5), 0, null));

        assertThat(provider.id()).isEqualTo("openrouter");
        assertThat(provider.type()).isEqualTo("openai-compatible");
        assertThat(provider.chatModel("a/b:free")).isInstanceOf(OpenAiChatModel.class)
                .isSameAs(provider.chatModel("a/b:free"))
                .isNotSameAs(provider.chatModel("other"));
    }

    @Test
    void anthropicBuildsCachedClientsWithoutNetwork() {
        LlmProvider provider = new AnthropicProviderFactory().create("anthropic", SETTINGS);
        assertThat(provider.chatModel("claude-x")).isInstanceOf(AnthropicChatModel.class)
                .isSameAs(provider.chatModel("claude-x"));
    }

    @Test
    void geminiBuildsCachedClientsWithoutNetwork() {
        LlmProvider provider = new GeminiProviderFactory().create("gemini", SETTINGS);
        assertThat(provider.chatModel("gemini-x")).isInstanceOf(GoogleAiGeminiChatModel.class)
                .isSameAs(provider.chatModel("gemini-x"));
    }

    @Test
    void everyProviderTypeStreamsWithACachedClientPerModel() {
        LlmProvider openAi = new OpenAiCompatibleProviderFactory().create("openai", SETTINGS);
        LlmProvider anthropic = new AnthropicProviderFactory().create("anthropic", SETTINGS);
        LlmProvider gemini = new GeminiProviderFactory().create("gemini", SETTINGS);

        assertThat(openAi.streamingChatModel("gpt-x")).isInstanceOf(OpenAiStreamingChatModel.class)
                .isSameAs(openAi.streamingChatModel("gpt-x")).isNotSameAs(openAi.streamingChatModel("other"));
        assertThat(anthropic.streamingChatModel("claude-x")).isInstanceOf(AnthropicStreamingChatModel.class)
                .isSameAs(anthropic.streamingChatModel("claude-x"));
        assertThat(gemini.streamingChatModel("gemini-x")).isInstanceOf(GoogleAiGeminiStreamingChatModel.class)
                .isSameAs(gemini.streamingChatModel("gemini-x"));
    }

    @Test
    void openAiCompatibleDisablesParallelToolCalls() {
        ChatRequestParameters params = new OpenAiCompatibleProviderFactory().create("openai", SETTINGS).parameters(ONE_TOOL);
        assertThat(params).isInstanceOf(OpenAiChatRequestParameters.class);
        assertThat(((OpenAiChatRequestParameters) params).parallelToolCalls()).isFalse();
        assertThat(params.temperature()).isEqualTo(0.7);
        assertThat(params.topP()).isEqualTo(0.9);
    }

    @Test
    void openAiAndAzureGetTheLimitInMaxCompletionTokens() {
        for (String url : new String[]{null, "https://api.openai.com/v1", "https://eu.api.openai.com/v1", "https://acme.openai.azure.com/openai/v1"}) {
            OpenAiChatRequestParameters params = openAiParameters(url);
            assertThat(params.maxCompletionTokens()).as(url).isEqualTo(100);
            assertThat(params.maxOutputTokens()).as(url).isNull();
        }
        for (String url : new String[]{"https://openrouter.ai/api/v1", "http://localhost:11434/v1", "https://notopenai.com/v1"}) {
            OpenAiChatRequestParameters params = openAiParameters(url);
            assertThat(params.maxOutputTokens()).as(url).isEqualTo(100);
            assertThat(params.maxCompletionTokens()).as(url).isNull();
        }
    }

    @Test
    void openAiModelsThatRefuseToolsWhileReasoningGetNoReasoningOnlyWithTools() {
        for (String model : new String[]{"gpt-5.6-luna", "gpt-5.6-terra", "gpt-6-luna", "gpt-6-sol", "gpt-6.1-terra", "gpt-6-luna-2026-11-01"}) {
            assertThat(effort(null, model, true)).as(model).isEqualTo("none");
            assertThat(effort(null, model, false)).as(model).isNull();
        }
        // gpt-4.1 does not know the field, and the others do not take "none"
        for (String model : new String[]{"gpt-4.1-mini", "gpt-5.4-mini", "gpt-5.5", "chat-latest", "gpt-6-astra", "gpt-6.2-sol"}) {
            assertThat(effort(null, model, true)).as(model).isNull();
        }
        assertThat(effort("https://openrouter.ai/api/v1", "gpt-6-luna", true)).isNull();
    }

    @Test
    void theOtherParametersStayWhenTheReasoningIsTurnedOff() {
        OpenAiChatRequestParameters params = (OpenAiChatRequestParameters) new OpenAiCompatibleProviderFactory()
                .create("openai", SETTINGS).parameters(ONE_TOOL, "gpt-6-luna", true);

        assertThat(params.maxCompletionTokens()).isEqualTo(100);
        assertThat(params.parallelToolCalls()).isFalse();
    }

    private static String effort(String url, String model, boolean withTools) {
        return ((OpenAiChatRequestParameters) new OpenAiCompatibleProviderFactory()
                .create("o", new ProviderSettings("k", url, Duration.ofSeconds(5), 0, null))
                .parameters(ONE_TOOL, model, withTools)).reasoningEffort();
    }

    private static OpenAiChatRequestParameters openAiParameters(String url) {
        return (OpenAiChatRequestParameters) new OpenAiCompatibleProviderFactory()
                .create("o", new ProviderSettings("k", url, Duration.ofSeconds(5), 0, null)).parameters(ONE_TOOL);
    }

    @Test
    void anthropicDisablesParallelToolUse() {
        ChatRequestParameters params = new AnthropicProviderFactory().create("anthropic", SETTINGS).parameters(ONE_TOOL);
        assertThat(params).isInstanceOf(AnthropicChatRequestParameters.class);
        assertThat(((AnthropicChatRequestParameters) params).disableParallelToolUse()).isTrue();
        assertCommon(params);
    }

    @Test
    void geminiHasNoParallelControl() {
        ChatRequestParameters params = new GeminiProviderFactory().create("gemini", SETTINGS).parameters(ONE_TOOL);
        assertThat(params).isNotInstanceOf(OpenAiChatRequestParameters.class)
                .isNotInstanceOf(AnthropicChatRequestParameters.class);
        assertCommon(params);
    }

    @Test
    void withoutOneToolFlagNothingIsForced() {
        CallOptions free = new CallOptions(null, null, null, false);
        assertThat(((OpenAiChatRequestParameters) new OpenAiCompatibleProviderFactory().create("o", SETTINGS).parameters(free))
                .parallelToolCalls()).isNull();
        assertThat(((AnthropicChatRequestParameters) new AnthropicProviderFactory().create("a", SETTINGS).parameters(free))
                .disableParallelToolUse()).isNull();
    }

    private static void assertCommon(ChatRequestParameters params) {
        assertThat(params.temperature()).isEqualTo(0.7);
        assertThat(params.topP()).isEqualTo(0.9);
        assertThat(params.maxOutputTokens()).isEqualTo(100);
    }
}
