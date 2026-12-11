package ai.agent.api.v1;

import ai.agent.api.v1.dto.ModelView;
import ai.agent.llm.ModelCatalog;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Models a client can use in {@code model}, OpenAI style: favorites first, then the discovered ones. */
@RestController
@RequestMapping("/v1/models")
public class ModelsV1Controller {

    private final ModelCatalog catalog;

    public ModelsV1Controller(ModelCatalog catalog) {
        this.catalog = catalog;
    }

    /** Where the scores come from, for the credit; shown when any model has scores. */
    static final ScoresInfo SCORES_INFO = new ScoresInfo(List.of(
            new Source("Artificial Analysis", "https://artificialanalysis.ai/"),
            new Source("OpenRouter", "https://openrouter.ai/models")));

    public record Source(String name, String url) {}

    public record ScoresInfo(List<Source> sources) {}

    /** Not paginated, like OpenAI's list of models; {@code scores_info} is null when no model has scores. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ModelList(String object, List<ModelView> data, @JsonProperty("scores_info") ScoresInfo scoresInfo) {}

    @GetMapping
    public ModelList list() {
        List<ModelView> models = catalog.entries().stream().map(ModelView::of).toList();
        boolean scored = models.stream().anyMatch(m -> m.scores() != null);
        return new ModelList("list", models, scored ? SCORES_INFO : null);
    }
}
