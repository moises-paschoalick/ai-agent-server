package ai.agent.llm.provider;

import ai.agent.llm.DiscoveredModel;
import ai.agent.llm.ModelListException;
import ai.agent.llm.ModelPricing;
import ai.agent.llm.ModelScores;
import ai.agent.llm.ModelLister;
import ai.agent.llm.ProviderSettings;
import tools.jackson.databind.JsonNode;

import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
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
 * {@code pricing.prompt} and {@code pricing.completion} (per token, as text), the price per 1M tokens;
 * with {@code benchmarks.artificial_analysis.intelligence_index}, the intelligence score. A list with
 * {@code benchmarks} (OpenRouter) is asked once more with {@code ?sort=most-popular} for the position of
 * each model in the weekly top; when that fails, the models come without popularity.
 */
@Slf4j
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
        List<DiscoveredModel> models = list(ModelListHttp.modelsUrl(settings.baseUrl(), DEFAULT_BASE_URL),
                Map.of("Authorization", "Bearer " + settings.apiKey()), settings.timeout());
        return OpenAiCompatibleProviderFactory.isOpenAi(settings.baseUrl()) ? withoutTools(models) : models;
    }

    /** OpenAI's list does not say which models take no tools here. */
    static List<DiscoveredModel> withoutTools(List<DiscoveredModel> models) {
        return models.stream().map(m -> OpenAiToolCalls.onlyInResponses(m.name()) ? m.withSupportsTools(false) : m).toList();
    }

    /** The models at {@code url} with their scores, and the weekly top when the list has benchmarks. */
    static List<DiscoveredModel> list(String url, Map<String, String> headers, Duration timeout) {
        JsonNode data = data(ModelListHttp.get(url, headers, timeout));
        List<DiscoveredModel> models = new ArrayList<>();
        boolean benchmarks = false;
        for (JsonNode item : data) {
            String id = ModelListHttp.text(item, "id");
            if (id != null) {
                benchmarks |= item.has("benchmarks");
                models.add(new DiscoveredModel(id, ModelListHttp.text(item, "name"),
                        ModelListHttp.integer(item, "context_length"),
                        ModelListHttp.epochSeconds(item, "created"), isChat(id, item), inputModalities(id, item),
                        outputModalities(id, item), supportsTools(item), pricing(item),
                        ModelScores.of(intelligence(item), null)));
            }
        }
        if (!benchmarks) {
            return models;
        }
        Map<String, Integer> top = popularity(url, headers, timeout);
        return models.stream()
                .map(m -> top.containsKey(m.name())
                        ? m.withScores(ModelScores.of(m.scores() == null ? null : m.scores().intelligence(),
                        top.get(m.name())))
                        : m)
                .toList();
    }

    private static JsonNode data(JsonNode body) {
        JsonNode data = body.get("data");
        if (data == null || !data.isArray()) {
            throw new ModelListException("no data list");
        }
        return data;
    }

    /** Position of each model in the weekly top (1 = most used); empty when the query fails. */
    static Map<String, Integer> popularity(String url, Map<String, String> headers, Duration timeout) {
        try {
            Map<String, Integer> positions = new HashMap<>();
            for (JsonNode item : data(ModelListHttp.get(url + "?sort=most-popular", headers, timeout))) {
                String id = ModelListHttp.text(item, "id");
                if (id != null) {
                    positions.putIfAbsent(id, positions.size() + 1);
                }
            }
            return positions;
        } catch (RuntimeException e) {
            // the message of some clients may carry the URL with a key: type only
            log.warn("Weekly top of the model list failed: {}", e.getClass().getSimpleName());
            return Map.of();
        }
    }

    /** Artificial Analysis Intelligence Index, as OpenRouter gives it; null when absent. */
    static Integer intelligence(JsonNode item) {
        JsonNode benchmarks = item.get("benchmarks");
        JsonNode analysis = benchmarks == null ? null : benchmarks.get("artificial_analysis");
        JsonNode index = analysis == null ? null : analysis.get("intelligence_index");
        return index != null && index.isNumber() ? (int) Math.round(index.doubleValue()) : null;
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
