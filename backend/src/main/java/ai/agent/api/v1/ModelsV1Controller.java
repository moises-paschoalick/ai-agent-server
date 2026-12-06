package ai.agent.api.v1;

import ai.agent.api.v1.dto.ModelView;
import ai.agent.llm.ModelCatalog;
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

    /** Not paginated, like OpenAI's list of models. */
    public record ModelList(String object, List<ModelView> data) {}

    @GetMapping
    public ModelList list() {
        return new ModelList("list", catalog.entries().stream().map(ModelView::of).toList());
    }
}
