package ai.agent.api.v1.dto;

import ai.agent.llm.ModelEntry;
import ai.agent.llm.ModelPricing;
import ai.agent.llm.ModelScores;
import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.List;

/**
 * OpenAI "model" object plus the fields the selector uses: {@code display_name},
 * {@code context_window}, {@code input_modalities}, {@code output_modalities} and
 * {@code supports_tools} (null when unknown), {@code pricing} (US$ per 1M tokens, null when unknown),
 * {@code scores} (intelligence and popularity, null when unknown) and {@code favorite}.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ModelView(String id, String object, long created, String ownedBy, String displayName,
                        Integer contextWindow, boolean favorite, List<String> inputModalities,
                        List<String> outputModalities, Boolean supportsTools,
                        ModelPricing pricing, ModelScores scores) {

    public static ModelView of(ModelEntry entry) {
        return new ModelView(entry.id(), "model", entry.created(), entry.ownedBy(), entry.displayName(),
                entry.contextWindow(), entry.favorite(), entry.inputModalities(),
                entry.outputModalities(), entry.supportsTools(), entry.pricing(),
                entry.scores());
    }
}
