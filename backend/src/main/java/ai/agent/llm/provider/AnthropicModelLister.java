package ai.agent.llm.provider;

import ai.agent.llm.DiscoveredModel;
import ai.agent.llm.ModelListException;
import ai.agent.llm.ModelLister;
import ai.agent.llm.ProviderSettings;
import tools.jackson.databind.JsonNode;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@code GET {baseUrl}/models} of the Anthropic API, following every page ({@code has_more},
 * {@code last_id}). Every Anthropic model is a chat model that also reads images.
 */
final class AnthropicModelLister implements ModelLister {

    static final String DEFAULT_BASE_URL = "https://api.anthropic.com/v1";
    static final String API_VERSION = "2023-06-01";
    private static final int MAX_PAGES = 20;

    private final ProviderSettings settings;

    AnthropicModelLister(ProviderSettings settings) {
        this.settings = settings;
    }

    @Override
    public List<DiscoveredModel> listModels() {
        String url = ModelListHttp.modelsUrl(settings.baseUrl(), DEFAULT_BASE_URL) + "?limit=1000";
        Map<String, String> headers = Map.of("x-api-key", settings.apiKey(), "anthropic-version", API_VERSION);
        List<DiscoveredModel> models = new ArrayList<>();
        String after = null;
        for (int page = 0; page < MAX_PAGES; page++) {
            JsonNode body = ModelListHttp.get(after == null ? url
                    : url + "&after_id=" + URLEncoder.encode(after, StandardCharsets.UTF_8), headers, settings.timeout());
            JsonNode data = body.get("data");
            if (data == null || !data.isArray()) {
                throw new ModelListException("no data list");
            }
            for (JsonNode item : data) {
                String id = ModelListHttp.text(item, "id");
                if (id != null) {
                    models.add(new DiscoveredModel(id, ModelListHttp.text(item, "display_name"),
                            ModelListHttp.integer(item, "max_input_tokens"),
                            ModelListHttp.epochSeconds(item, "created_at"), true, ModelListHttp.TEXT_IMAGE));
                }
            }
            JsonNode hasMore = body.get("has_more");
            after = ModelListHttp.text(body, "last_id");
            if (hasMore == null || !hasMore.asBoolean() || after == null) {
                return models;
            }
        }
        return models;
    }
}
