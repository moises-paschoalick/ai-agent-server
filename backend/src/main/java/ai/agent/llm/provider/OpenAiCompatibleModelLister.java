package ai.agent.llm.provider;

import ai.agent.llm.DiscoveredModel;
import ai.agent.llm.ModelListException;
import ai.agent.llm.ModelPricing;
import ai.agent.llm.ModelLister;
import ai.agent.llm.ProviderSettings;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@code GET {baseUrl}/models} of an OpenAI-compatible API. Reads {@code id}, {@code created} and,
 * when present (OpenRouter), {@code name}, {@code context_length} and
 * {@code architecture.input_modalities} and {@code architecture.output_modalities}. A model with
 * output modalities but no "text" among them is not a chat model. Without {@code input_modalities}
 * (OpenAI, xAI) the known vision families are marked text and image; without
 * {@code output_modalities} the chat models that also draw ({@code gemini-*-image},
 * {@code grok-*-image}) are marked text and image; the others stay unknown. With
 * {@code supported_parameters} (OpenRouter), a model without "tools" there does not take tools; with
 * {@code pricing.prompt} and {@code pricing.completion} (per token, as text), the price per 1M tokens.
 */
final class OpenAiCompatibleModelLister implements ModelLister {

    static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";

    /** Known non-chat model families of APIs that do not describe their models (OpenAI, xAI). */
    private static final Pattern NOT_CHAT = Pattern.compile(
            "embedding|whisper|tts|dall-e|gpt-image|imagen|moderation|transcribe|realtime|sora|davinci|babbage",
            Pattern.CASE_INSENSITIVE);

    /** Model families of OpenAI and xAI known to read images. */
    private static final Pattern VISION = Pattern.compile(
            "gpt-4o|gpt-4\\.1|gpt-4\\.5|gpt-5|chatgpt-4o|^o1(?!-mini)|^o3(?!-mini)|^o4|vision|grok-4",
            Pattern.CASE_INSENSITIVE);

    /** Chat model families that also return images, for APIs that do not describe their models. */
    static final Pattern DRAWS = Pattern.compile("(gemini|grok)-[^/]*-image", Pattern.CASE_INSENSITIVE);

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
                        ModelListHttp.epochSeconds(item, "created"), isChat(id, item), inputModalities(id, item),
                        outputModalities(id, item), supportsTools(item), pricing(item)));
            }
        }
        return models;
    }

    static boolean isChat(String id, JsonNode item) {
        List<String> output = modalities(item, "output_modalities");
        if (output != null) {
            return output.contains("text");
        }
        return !NOT_CHAT.matcher(id).find();
    }

    static List<String> outputModalities(String id, JsonNode item) {
        List<String> output = modalities(item, "output_modalities");
        if (output != null) {
            return output;
        }
        return DRAWS.matcher(id).find() ? ModelListHttp.TEXT_IMAGE : null;
    }

    /** Price per 1M tokens; null without both prices, or with a negative (variable) one. */
    static ModelPricing pricing(JsonNode item) {
        JsonNode pricing = item.get("pricing");
        if (pricing == null || !pricing.isObject()) {
            return null;
        }
        BigDecimal input = perMillion(pricing.get("prompt"));
        BigDecimal output = perMillion(pricing.get("completion"));
        if (input == null || output == null || input.signum() < 0 || output.signum() < 0) {
            return null;
        }
        return new ModelPricing(input.doubleValue(), output.doubleValue());
    }

    private static BigDecimal perMillion(JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        try {
            return new BigDecimal(value.isString() ? value.stringValue().strip() : value.toString())
                    .movePointRight(6);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static Boolean supportsTools(JsonNode item) {
        JsonNode parameters = item.get("supported_parameters");
        if (parameters == null || !parameters.isArray()) {
            return null;
        }
        for (JsonNode parameter : parameters) {
            if (parameter.isString() && "tools".equals(parameter.stringValue())) {
                return true;
            }
        }
        return false;
    }

    private static List<String> modalities(JsonNode item, String field) {
        JsonNode architecture = item.get("architecture");
        JsonNode list = architecture == null ? null : architecture.get(field);
        if (list == null || !list.isArray()) {
            return null;
        }
        List<String> modalities = new ArrayList<>();
        for (JsonNode modality : list) {
            if (modality.isString()) {
                modalities.add(modality.stringValue());
            }
        }
        return modalities;
    }

    static List<String> inputModalities(String id, JsonNode item) {
        List<String> input = modalities(item, "input_modalities");
        if (input != null) {
            return input;
        }
        return VISION.matcher(id).find() ? ModelListHttp.TEXT_IMAGE : null;
    }
}
