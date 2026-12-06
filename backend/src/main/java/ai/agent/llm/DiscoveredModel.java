package ai.agent.llm;

import java.util.List;

/**
 * One model published by a provider. {@code name} is the provider's own id (without the
 * "provider:" prefix); {@code displayName} and {@code contextWindow} are null when the provider
 * does not say; {@code created} is in Unix seconds, 0 when unknown; {@code chat} is false for
 * embedding, image, audio and moderation models; {@code inputModalities} ("text", "image", ...) is
 * null when neither the provider nor the model family tells.
 */
public record DiscoveredModel(String name, String displayName, Integer contextWindow, long created, boolean chat,
                              List<String> inputModalities) {

    public DiscoveredModel {
        inputModalities = inputModalities == null ? null : List.copyOf(inputModalities);
    }

    public DiscoveredModel(String name, String displayName, Integer contextWindow, long created, boolean chat) {
        this(name, displayName, contextWindow, created, chat, null);
    }
}
