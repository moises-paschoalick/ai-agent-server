package ai.agent.llm;

import ai.agent.errors.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Whether a model refuses tools: the discovery says so (OpenRouter's {@code supported_parameters}),
 * or the provider already refused tools for it since the server started. Only the cached discovery
 * list is read, so a chat never waits for a provider's /models.
 */
@Component
public class ToolSupport {

    /** Provider messages that refuse tools, e.g. "the model does not support function calling". */
    private static final Pattern REFUSAL = Pattern.compile(
            "(does not|doesn't|do not|not) support[^.]{0,40}(function[ _-]?call|tool)"
                    + "|(function[ _-]?call|tool)[^.]{0,40}(not supported|unsupported)"
                    // OpenAI, of a model that takes tools only in the Responses API or without reasoning
                    + "|function tools conflict",
            Pattern.CASE_INSENSITIVE);

    private final Function<String, ResolvedModel> resolver;
    private final BiFunction<String, String, DiscoveredModel> discovered;
    private final Set<String> refused = ConcurrentHashMap.newKeySet();

    @Autowired
    public ToolSupport(ModelRouter router, ModelDiscovery discovery) {
        this(router::resolve, discovery::cached);
    }

    ToolSupport(Function<String, ResolvedModel> resolver, BiFunction<String, String, DiscoveredModel> discovered) {
        this.resolver = resolver;
        this.discovered = discovered;
    }

    /** Never refuses (tests). */
    public static ToolSupport none() {
        return new ToolSupport(model -> null, (provider, name) -> null);
    }

    public boolean refusesTools(String model) {
        ResolvedModel resolved = resolve(model);
        if (resolved == null) {
            return false;
        }
        if (refused.contains(key(resolved))) {
            return true;
        }
        DiscoveredModel known = discovered.apply(resolved.providerId(), resolved.modelName());
        return known != null && Boolean.FALSE.equals(known.supportsTools());
    }

    /** Remembers, until the server restarts, that the provider refused tools for this model. */
    public void markRefused(String model) {
        ResolvedModel resolved = resolve(model);
        if (resolved != null) {
            refused.add(key(resolved));
        }
    }

    /** The provider refused the call because the model takes no tools. */
    public static boolean isRefusal(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t.getMessage() != null && REFUSAL.matcher(t.getMessage()).find()) {
                return true;
            }
        }
        return false;
    }

    private ResolvedModel resolve(String model) {
        try {
            return resolver.apply(model);
        } catch (ApiException e) {
            return null; // the call itself reports the bad model
        }
    }

    private static String key(ResolvedModel resolved) {
        return resolved.providerId() + ":" + resolved.modelName();
    }
}
