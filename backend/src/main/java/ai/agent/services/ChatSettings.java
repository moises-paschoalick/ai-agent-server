package ai.agent.services;

import ai.agent.errors.ValidationException;
import ai.agent.llm.ModelRouter;
import ai.agent.llm.keys.LlmSettings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/**
 * Global system prompt and model of the sync chat. Kept in memory: a PUT lasts until the next
 * restart, and the initial values come from agent.chat.system-prompt and the default model. Until a
 * model is chosen, the model is the current default, which follows the keys saved in the playground.
 */
@Component
public class ChatSettings {

    static final int MAX_SYSTEM_PROMPT_LENGTH = 20_000;

    private final ModelRouter router;
    private final Supplier<String> defaultModel;
    private volatile String systemPrompt;
    /** Null: the default model. */
    private volatile String model;

    @Autowired
    public ChatSettings(ModelRouter router, @Value("${agent.chat.system-prompt:}") String systemPrompt, LlmSettings llm) {
        this(router, systemPrompt, () -> llm.current().defaultModel());
    }

    ChatSettings(ModelRouter router, String systemPrompt, String defaultModel) {
        this(router, systemPrompt, () -> defaultModel);
    }

    private ChatSettings(ModelRouter router, String systemPrompt, Supplier<String> defaultModel) {
        this.router = router;
        this.systemPrompt = systemPrompt;
        this.defaultModel = defaultModel;
    }

    public String systemPrompt() {
        return systemPrompt;
    }

    /** Empty means no system prompt. */
    public void setSystemPrompt(String value) {
        if (value == null) {
            throw new ValidationException("system_prompt is required (use \"\" for none)");
        }
        if (value.length() > MAX_SYSTEM_PROMPT_LENGTH) {
            throw new ValidationException("system_prompt must have at most " + MAX_SYSTEM_PROMPT_LENGTH + " characters");
        }
        this.systemPrompt = value;
    }

    public String model() {
        String chosen = model;
        return chosen != null ? chosen : defaultModel.get();
    }

    /** Empty goes back to the default model; anything else must resolve to an active provider. */
    public void setModel(String value) {
        if (value == null || value.isBlank()) {
            this.model = null;
            return;
        }
        router.resolve(value);
        this.model = value.strip();
    }
}
