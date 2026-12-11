package ai.agent.costs;

import ai.agent.errors.ApiException;
import ai.agent.llm.DiscoveredModel;
import ai.agent.llm.ModelDiscovery;
import ai.agent.llm.ModelPricing;
import ai.agent.llm.ModelRouter;
import ai.agent.llm.ResolvedModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Price per 1M tokens of a model, read only from what the discovery already cached (no network call in
 * the middle of an answer); null when unknown. Aliases resolve to their target.
 */
@Component
public class ModelPrices {

    private final Function<String, ResolvedModel> resolver;
    private final BiFunction<String, String, DiscoveredModel> cached;

    @Autowired
    public ModelPrices(ModelRouter router, ModelDiscovery discovery) {
        this(router::resolve, discovery::cachedComplete);
    }

    ModelPrices(Function<String, ResolvedModel> resolver, BiFunction<String, String, DiscoveredModel> cached) {
        this.resolver = resolver;
        this.cached = cached;
    }

    /** Never knows a price (tests). */
    public static ModelPrices none() {
        return new ModelPrices(model -> null, (provider, name) -> null);
    }

    public ModelPricing pricing(String model) {
        ResolvedModel resolved;
        try {
            resolved = model == null ? null : resolver.apply(model);
        } catch (ApiException e) {
            return null;
        }
        if (resolved == null) {
            return null;
        }
        DiscoveredModel known = cached.apply(resolved.providerId(), resolved.modelName());
        return known == null ? null : known.pricing();
    }
}
