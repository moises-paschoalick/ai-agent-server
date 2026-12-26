package ai.agent.llm;

import ai.agent.errors.ApiException;
import ai.agent.llm.provider.AnthropicProviderFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whether a model takes {@code temperature} and {@code top_p}. Anthropic's models after the 4.6
 * generation (Opus 4.7 and later, Sonnet 5, Haiku 5.5, Fable, Mythos) refuse them with a 400
 * ("temperature is deprecated for this model"), so they are not sent to those models. OpenAI's
 * reasoning models refuse them too while they reason, which is their default: GPT-5.5 and later, the first GPT-5, the
 * o series and chat-latest. GPT-5.1 to 5.4 take them. Gemini 4 ignores them (to become a 400). Other models take them.
 */
@Component
public class SamplingSupport {

    /** claude-opus-4-6, claude-sonnet-4-20250514, claude-haiku-4-5-20251001, claude-haiku-5-5. */
    private static final Pattern VERSIONED = Pattern.compile("claude-(?:opus|sonnet|haiku)-(\\d+)(?:-(\\d{1,2}))?(?:-\\d{8})?");

    /** gpt-5.6-terra, gpt-5-mini, gpt-6.2-sol, openai/gpt-6.2-sol (OpenRouter), o3-mini, gemini-4-hydrogen. */
    private static final Pattern REASONING = Pattern.compile("(?:openai/)?(?:gpt-[6-9]\\b|gpt-5\\.(?:[5-9]|\\d{2})\\b"
            + "|gpt-5(?![.\\d]|-chat)|o[134]\\b|chat-latest\\b)|(?:google/)?gemini-4\\b");

    private final Function<String, ResolvedModel> resolver;
    private final Function<String, String> typeOfProvider;

    @Autowired
    public SamplingSupport(ModelRouter router, ProviderRegistry registry) {
        this(router::resolve, providerId -> registry.provider(providerId).type());
    }

    SamplingSupport(Function<String, ResolvedModel> resolver, Function<String, String> typeOfProvider) {
        this.resolver = resolver;
        this.typeOfProvider = typeOfProvider;
    }

    /** Every model takes them (tests). */
    public static SamplingSupport any() {
        return new SamplingSupport(model -> null, providerId -> null);
    }

    /** By the model value a client sends ("provider:model" or an alias). */
    public boolean accepts(String model) {
        try {
            ResolvedModel resolved = resolver.apply(model);
            return resolved == null || accepts(typeOfProvider.apply(resolved.providerId()), resolved.modelName());
        } catch (ApiException e) {
            return true; // the call itself reports the bad model
        }
    }

    public static boolean accepts(String providerType, String modelName) {
        if (modelName == null) {
            return true;
        }
        String name = modelName.strip().toLowerCase(Locale.ROOT);
        if (REASONING.matcher(name).lookingAt()) {
            return false;
        }
        if (!AnthropicProviderFactory.TYPE.equals(providerType)) {
            return true;
        }
        if (!name.startsWith("claude-") || name.startsWith("claude-3") || name.startsWith("claude-2")
                || name.startsWith("claude-instant")) {
            return true;
        }
        Matcher versioned = VERSIONED.matcher(name);
        if (!versioned.matches()) {
            return false; // Fable, Mythos and families that came after the 4.6 generation
        }
        int major = Integer.parseInt(versioned.group(1));
        int minor = versioned.group(2) == null ? 0 : Integer.parseInt(versioned.group(2));
        return major < 4 || (major == 4 && minor <= 6);
    }
}
