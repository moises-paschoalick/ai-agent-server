package ai.agent.llm;

import java.util.List;

/**
 * One model published by a provider. {@code name} is the provider's own id (without the
 * "provider:" prefix); {@code displayName} and {@code contextWindow} are null when the provider
 * does not say; {@code created} is in Unix seconds, 0 when unknown; {@code chat} is false for
 * embedding, image, audio and moderation models; {@code inputModalities} ("text", "image", ...) is
 * null when neither the provider nor the model family tells; {@code outputModalities} likewise
 * ("text", or "text" and "image" for a chat model that also draws); {@code supportsTools} is null
 * when the provider does not say whether the model takes tools; {@code pricing} is null when the
 * provider gives no fixed price.
 */
public record DiscoveredModel(String name, String displayName, Integer contextWindow, long created, boolean chat,
                              List<String> inputModalities, List<String> outputModalities, Boolean supportsTools,
                              ModelPricing pricing) {

    public DiscoveredModel {
        inputModalities = inputModalities == null ? null : List.copyOf(inputModalities);
        outputModalities = outputModalities == null ? null : List.copyOf(outputModalities);
    }

    public DiscoveredModel(String name, String displayName, Integer contextWindow, long created, boolean chat,
                           List<String> inputModalities, List<String> outputModalities, Boolean supportsTools) {
        this(name, displayName, contextWindow, created, chat, inputModalities, outputModalities, supportsTools, null);
    }

    public DiscoveredModel(String name, String displayName, Integer contextWindow, long created, boolean chat,
                           List<String> inputModalities, List<String> outputModalities) {
        this(name, displayName, contextWindow, created, chat, inputModalities, outputModalities, null);
    }

    public DiscoveredModel(String name, String displayName, Integer contextWindow, long created, boolean chat,
                           List<String> inputModalities) {
        this(name, displayName, contextWindow, created, chat, inputModalities, null, null);
    }

    public DiscoveredModel(String name, String displayName, Integer contextWindow, long created, boolean chat) {
        this(name, displayName, contextWindow, created, chat, null, null, null);
    }
}
