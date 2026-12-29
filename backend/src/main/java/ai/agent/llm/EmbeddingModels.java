package ai.agent.llm;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.util.List;

/**
 * Curated embedding models ({@code embedding-models.json}, written by hand) with the price in US$ per 1M tokens: the
 * discovery leaves embedding models out. A missing or invalid file leaves the list empty and logs a warning.
 */
@Slf4j
@Component
public class EmbeddingModels {

    static final String FILE = "embedding-models.json";
    /** Providers that may give the default model, in this order. */
    private static final List<String> DEFAULT_ORDER = List.of("openai", "gemini");

    public record EmbeddingModelInfo(String id, boolean recommended, Double price, String note) {

        public String providerId() {
            return id.substring(0, id.indexOf(':'));
        }
    }

    private final List<EmbeddingModelInfo> models;

    public EmbeddingModels() {
        this(EmbeddingModels.class.getClassLoader().getResourceAsStream(FILE));
    }

    EmbeddingModels(InputStream in) {
        List<EmbeddingModelInfo> read = List.of();
        if (in == null) {
            log.warn("{} not found: no curated embedding models", FILE);
        } else {
            try (in) {
                read = List.copyOf(JsonMapper.builder().build().readValue(in, new TypeReference<List<EmbeddingModelInfo>>() {}));
            } catch (Exception e) {
                log.warn("{} could not be read: no curated embedding models ({})", FILE, e.getClass().getSimpleName());
            }
        }
        this.models = read;
    }

    /** The models of the providers that have a key. */
    public List<EmbeddingModelInfo> available(ProviderRegistry providers) {
        return models.stream().filter(m -> providers.isActive(m.providerId())).toList();
    }

    /** The recommended model of the first active provider that has one; null when none has. */
    public String recommended(ProviderRegistry providers) {
        return DEFAULT_ORDER.stream().filter(providers::isActive)
                .flatMap(p -> models.stream().filter(m -> m.recommended() && m.providerId().equals(p)))
                .map(EmbeddingModelInfo::id).findFirst().orElse(null);
    }

    /** Null when the model is not in the list. */
    public ModelPricing pricing(String model) {
        return models.stream().filter(m -> m.id().equals(model) && m.price() != null)
                .map(m -> new ModelPricing(m.price(), 0)).findFirst().orElse(null);
    }
}
