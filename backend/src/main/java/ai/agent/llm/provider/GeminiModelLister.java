package ai.agent.llm.provider;

import ai.agent.llm.DiscoveredModel;
import ai.agent.llm.ModelLister;
import ai.agent.llm.ProviderSettings;
import dev.langchain4j.model.catalog.ModelDescription;
import dev.langchain4j.model.catalog.ModelType;
import dev.langchain4j.model.googleai.GoogleAiGeminiModelCatalog;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Gemini models through LangChain4j's catalog, which already follows the pages and tells chat
 * ({@code generateContent}) from embedding models. The "gemini-" models all read images; the
 * "gemini-*-image" ones also return images, and the "imagen-" ones only draw, so they are not chat
 * models even when the catalog does not say.
 */
final class GeminiModelLister implements ModelLister {

    private static final Set<ModelType> NOT_CHAT = Set.of(ModelType.EMBEDDING, ModelType.IMAGE_GENERATION,
            ModelType.AUDIO_TRANSCRIPTION, ModelType.AUDIO_GENERATION, ModelType.MODERATION, ModelType.SCORING);

    private final Supplier<List<ModelDescription>> source;

    GeminiModelLister(ProviderSettings settings) {
        GoogleAiGeminiModelCatalog.Builder builder = GoogleAiGeminiModelCatalog.builder()
                .apiKey(settings.apiKey())
                .timeout(settings.timeout());
        if (settings.baseUrl() != null) {
            builder.baseUrl(settings.baseUrl());
        }
        this.source = builder.build()::listModels;
    }

    GeminiModelLister(Supplier<List<ModelDescription>> source) {
        this.source = source;
    }

    @Override
    public List<DiscoveredModel> listModels() {
        return source.get().stream()
                .filter(m -> m.name() != null)
                .map(GeminiModelLister::toModel)
                .toList();
    }

    static DiscoveredModel toModel(ModelDescription m) {
        // LangChain4j falls back to the id when Gemini sends no display name
        String displayName = m.displayName() == null || m.displayName().equals(m.name()) ? null : m.displayName();
        return new DiscoveredModel(m.name(), displayName, m.maxInputTokens(),
                m.createdAt() == null ? 0 : m.createdAt().getEpochSecond(),
                !m.name().startsWith("imagen") && (m.type() == null || !NOT_CHAT.contains(m.type())),
                m.name().startsWith("gemini-") ? ModelListHttp.TEXT_IMAGE : null,
                OpenAiCompatibleModelLister.DRAWS.matcher(m.name()).find() ? ModelListHttp.TEXT_IMAGE : null);
    }
}
