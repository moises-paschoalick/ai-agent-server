package ai.agent.llm.provider;

import ai.agent.llm.DiscoveredModel;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** OpenRouter's public model list (no key), with prices, scores and the weekly top. */
public final class OpenRouterPublicList {

    public static final String URL = "https://openrouter.ai/api/v1/models";

    private OpenRouterPublicList() {
    }

    public static List<DiscoveredModel> fetch(Duration timeout) {
        return OpenAiCompatibleModelLister.list(URL, Map.of(), timeout);
    }
}
