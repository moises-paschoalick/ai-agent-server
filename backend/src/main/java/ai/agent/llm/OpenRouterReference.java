package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import ai.agent.llm.provider.OpenRouterPublicList;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * OpenRouter's public model list, read without a key, as the reference for the scores (and, when the
 * provider gives none, the price) of the same models served directly by OpenAI, Anthropic, Gemini and
 * xAI. Kept for the discovery ttl (failure ttl after a failure); off with {@code AGENT_MODEL_SCORES=off}.
 */
@Slf4j
@Component
public class OpenRouterReference {

    /** Provider id to the creator prefix OpenRouter uses for the same models. */
    static final Map<String, String> PREFIXES = Map.of(
            "openai", "openai/", "anthropic", "anthropic/", "gemini", "google/", "xai", "x-ai/");

    private final boolean enabled;
    private final Supplier<List<DiscoveredModel>> source;
    private final AgentLlmProperties.Discovery settings;
    private final LongSupplier clock;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    private Map<String, DiscoveredModel> byName = Map.of();
    private long expiresAt = Long.MIN_VALUE;
    private CompletableFuture<Map<String, DiscoveredModel>> inFlight;

    @Autowired
    public OpenRouterReference(@Value("${agent.llm.model-scores:openrouter}") String mode, AgentLlmProperties properties) {
        this(!"off".equalsIgnoreCase(mode.strip()), null, properties.discovery(), System::currentTimeMillis);
    }

    OpenRouterReference(boolean enabled, Supplier<List<DiscoveredModel>> source, AgentLlmProperties.Discovery settings,
                        LongSupplier clock) {
        this.enabled = enabled;
        this.settings = settings;
        this.source = source != null ? source : () -> OpenRouterPublicList.fetch(settings.timeout());
        this.clock = clock;
    }

    /** Never consulted (tests). */
    public static OpenRouterReference off() {
        return new OpenRouterReference(false, List::of, AgentLlmProperties.Discovery.DEFAULTS, () -> 0);
    }

    public boolean enabled() {
        return enabled;
    }

    /** The last list read, by model id, without querying; empty before the first answer. */
    synchronized Map<String, DiscoveredModel> cachedModels() {
        return byName;
    }

    /** The cached list by model id, or a query that fills it; completes with an empty map on failure. */
    synchronized CompletableFuture<Map<String, DiscoveredModel>> models() {
        if (clock.getAsLong() < expiresAt) {
            return CompletableFuture.completedFuture(byName);
        }
        if (inFlight == null) {
            CompletableFuture<Map<String, DiscoveredModel>> query = CompletableFuture.supplyAsync(this::fetch, executor);
            inFlight = query;
            query.whenComplete((models, error) -> store(models));
        }
        return inFlight;
    }

    private Map<String, DiscoveredModel> fetch() {
        try {
            return source.get().stream()
                    .collect(Collectors.toMap(DiscoveredModel::name, Function.identity(), (a, b) -> a));
        } catch (RuntimeException e) {
            log.warn("OpenRouter's public model list failed: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private synchronized void store(Map<String, DiscoveredModel> models) {
        long now = clock.getAsLong();
        byName = models == null ? Map.of() : models;
        expiresAt = now + (models == null ? settings.failureTtl() : settings.ttl()).toMillis();
        inFlight = null;
    }

    /**
     * The name OpenRouter tends to give a provider's model id: without a date suffix and with dotted
     * versions ({@code claude-opus-4-5-20251101} to {@code claude-opus-4.5}).
     */
    static String openRouterName(String name) {
        String undated = name.replaceFirst("-\\d{8}$", "");
        return undated.replaceAll("(?<=-\\d)-(?=\\d(?:-|$))", ".");
    }

    /**
     * The model with the scores of the same model on OpenRouter, and its price when it has none;
     * unchanged when the provider has no known prefix or OpenRouter does not list the model.
     */
    static DiscoveredModel complete(String providerId, DiscoveredModel model, Map<String, DiscoveredModel> reference) {
        String prefix = PREFIXES.get(providerId);
        DiscoveredModel same = prefix == null ? null : reference.get(prefix + model.name());
        if (same == null && prefix != null) {
            same = reference.get(prefix + openRouterName(model.name()));
        }
        if (same == null) {
            return model;
        }
        DiscoveredModel completed = model.scores() == null ? model.withScores(same.scores()) : model;
        return completed.pricing() == null ? completed.withPricing(same.pricing()) : completed;
    }

    @PreDestroy
    void close() {
        executor.shutdownNow();
    }
}
