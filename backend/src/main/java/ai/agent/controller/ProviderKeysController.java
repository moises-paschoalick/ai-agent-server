package ai.agent.controller;

import ai.agent.errors.ValidationException;
import ai.agent.llm.keys.LlmSettings;
import ai.agent.api.v1.dto.ListResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * The API keys of the LLM providers, set from the playground's settings: saved encrypted, in effect without a restart,
 * and never answered whole (only the first and last characters). A key set by an environment variable is shown with
 * {@code source: env} and cannot be changed here.
 */
@RestController
@RequestMapping("/providers")
public class ProviderKeysController {

    private final LlmSettings settings;

    public ProviderKeysController(LlmSettings settings) {
        this.settings = settings;
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ProviderKey(String id, String source, String maskedKey) {

        static ProviderKey of(LlmSettings.KeyStatus status) {
            return new ProviderKey(status.providerId(), status.source().name().toLowerCase(), status.masked());
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record KeyRequest(String apiKey) {}

    @GetMapping
    public ListResponse<ProviderKey> list() {
        return new ListResponse<>("list", settings.keys().stream().map(ProviderKey::of).toList(), null, null, false);
    }

    @PutMapping("/{id}/key")
    public ProviderKey save(@PathVariable String id, @RequestBody(required = false) KeyRequest request) {
        if (request == null || request.apiKey() == null) {
            throw new ValidationException("api_key is required.", "api_key");
        }
        return ProviderKey.of(settings.save(id, request.apiKey()));
    }

    @DeleteMapping("/{id}/key")
    public ProviderKey remove(@PathVariable String id) {
        return ProviderKey.of(settings.remove(id));
    }
}
