package com.agentcore.llm.provider;

import com.agentcore.llm.CallOptions;
import com.agentcore.llm.LlmProvider;
import com.agentcore.llm.ProviderSettings;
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
        assertCommon(params);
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
