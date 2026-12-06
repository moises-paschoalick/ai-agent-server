package ai.agent.llm.provider;

import ai.agent.llm.DiscoveredModel;
import ai.agent.llm.ModelListException;
import ai.agent.llm.ModelLister;
import ai.agent.llm.ProviderSettings;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@code GET {baseUrl}/models} of an OpenAI-compatible API. Reads {@code id}, {@code created} and,
 * when present (OpenRouter), {@code name}, {@code context_length} and
 * {@code architecture.input_modalities} and {@code architecture.output_modalities}. Without
 * {@code input_modalities} (OpenAI, xAI) the known vision families are marked text and image and the
 * others stay unknown.
 */
final class OpenAiCompatibleModelLister implements ModelLister {

    static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";

    /** Known non-chat model families of APIs that do not describe their models (OpenAI, xAI). */
    private static final Pattern NOT_CHAT = Pattern.compile(
            "embedding|whisper|tts|dall-e|gpt-image|moderation|transcribe|realtime|sora|davinci|babbage",
            Pattern.CASE_INSENSITIVE);

    /** Model families of OpenAI and xAI known to read images. */
    private static final Pattern VISION = Pattern.compile(
            "gpt-4o|gpt-4\\.1|gpt-4\\.5|gpt-5|chatgpt-4o|^o1(?!-mini)|^o3(?!-mini)|^o4|vision|grok-4",
            Pattern.CASE_INSENSITIVE);

    private final ProviderSettings settings;

    OpenAiCompatibleModelLister(ProviderSettings settings) {
        this.settings = settings;
    }

    @Override
    public List<DiscoveredModel> listModels() {
        JsonNode body = ModelListHttp.get(ModelListHttp.modelsUrl(settings.baseUrl(), DEFAULT_BASE_URL),
                Map.of("Authorization", "Bearer " + settings.apiKey()), settings.timeout());
        JsonNode data = body.get("data");
        if (data == null || !data.isArray()) {
            throw new ModelListException("no data list");
        }
        List<DiscoveredModel> models = new ArrayList<>();
        for (JsonNode item : data) {
            String id = ModelListHttp.text(item, "id");
            if (id != null) {
                models.add(new DiscoveredModel(id, ModelListHttp.text(item, "name"),
                        ModelListHttp.integer(item, "context_length"),
                        ModelListHttp.epochSeconds(item, "created"), isChat(id, item), inputModalities(id, item)));
            }
        }
        return models;
    }

    static boolean isChat(String id, JsonNode item) {
        JsonNode architecture = item.get("architecture");
        JsonNode output = architecture == null ? null : architecture.get("output_modalities");
        if (output != null && output.isArray()) {
            for (JsonNode modality : output) {
                if (modality.isString() && "text".equals(modality.stringValue())) {
                    return true;
                }
            }
            return false;
        }
        return !NOT_CHAT.matcher(id).find();
    }

    static List<String> inputModalities(String id, JsonNode item) {
        JsonNode architecture = item.get("architecture");
        JsonNode input = architecture == null ? null : architecture.get("input_modalities");
        if (input != null && input.isArray()) {
            List<String> modalities = new ArrayList<>();
            for (JsonNode modality : input) {
                if (modality.isString()) {
                    modalities.add(modality.stringValue());
                }
            }
            return modalities;
        }
        return VISION.matcher(id).find() ? ModelListHttp.TEXT_IMAGE : null;
    }
}
