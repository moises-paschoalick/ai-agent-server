package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import ai.agent.llm.keys.LlmSettings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Models offered to clients.
 * <ul>
 *   <li>{@link #models()} (GET /models): the default model, then the aliases, then the models declared in
 *   {@code agent.llm.providers.<id>.models} of every active provider, without duplicates.</li>
 *   <li>{@link #entries()} (GET /v1/models): the same favorites, followed by the models discovered from
 *   the active providers, grouped by provider id.</li>
 * </ul>
 */
@Component
public class ModelCatalog {

    static final String ALIAS_OWNER = "alias";

    private final Supplier<AgentLlmProperties> settings;
    private final ProviderRegistry registry;
    private final ModelDiscovery discovery;

    public ModelCatalog(AgentLlmProperties properties, ProviderRegistry registry, ModelDiscovery discovery) {
        this(() -> properties, registry, discovery);
    }

    /** Follows the keys saved in the playground. */
    @Autowired
    public ModelCatalog(LlmSettings llm, ProviderRegistry registry, ModelDiscovery discovery) {
        this(llm::current, registry, discovery);
    }

    private ModelCatalog(Supplier<AgentLlmProperties> settings, ProviderRegistry registry, ModelDiscovery discovery) {
        this.settings = settings;
        this.registry = registry;
        this.discovery = discovery;
    }

    public List<String> models() {
        AgentLlmProperties properties = settings.get();
        Set<String> models = new LinkedHashSet<>();
        if (registry.hasDefault()) {
            models.add(properties.defaultModel());
        }
        models.addAll(new TreeMap<>(properties.aliases()).keySet());
        declared().forEach((id, provider) -> provider.models().forEach(model -> models.add(id + ":" + model)));
        return List.copyOf(models);
    }

    public List<ModelEntry> entries() {
        Map<String, List<DiscoveredModel>> discovered = discovery.models();
        Map<String, DiscoveredModel> known = new HashMap<>();
        discovered.forEach((providerId, list) -> list.forEach(m -> known.put(providerId + ":" + m.name(), m)));

        AgentLlmProperties properties = settings.get();
        Map<String, ModelEntry> entries = new LinkedHashMap<>();
        if (registry.hasDefault()) {
            String defaultModel = properties.defaultModel();
            entries.put(defaultModel, entry(defaultModel, registry.defaultModel().providerId(), known.get(defaultModel), true));
        }
        new TreeMap<>(properties.aliases()).forEach((name, alias) -> {
            DiscoveredModel target = known.get(alias.model());
            entries.putIfAbsent(name, new ModelEntry(name, ALIAS_OWNER, alias.model(),
                    target == null ? null : target.contextWindow(), 0, true,
                    target == null ? null : target.inputModalities(),
                    target == null ? null : target.outputModalities(),
                    target == null ? null : target.supportsTools(),
                    target == null ? null : target.pricing(),
                    target == null ? null : target.scores()));
        });
        declared().forEach((providerId, provider) -> provider.models().forEach(model -> {
            String id = providerId + ":" + model;
            entries.putIfAbsent(id, entry(id, providerId, known.get(id), true));
        }));
        new TreeMap<>(discovered).forEach((providerId, list) -> list.stream()
                .sorted(Comparator.comparing(DiscoveredModel::name))
                .forEach(m -> {
                    String id = providerId + ":" + m.name();
                    entries.putIfAbsent(id, entry(id, providerId, m, false));
                }));
        return List.copyOf(entries.values());
    }

    /** Declared providers with an api-key, by id. */
    private Map<String, AgentLlmProperties.Provider> declared() {
        Map<String, AgentLlmProperties.Provider> active = new TreeMap<>();
        settings.get().providers().forEach((id, provider) -> {
            if (registry.isActive(id)) {
                active.put(id, provider);
            }
        });
        return active;
    }

    private static ModelEntry entry(String id, String providerId, DiscoveredModel known, boolean favorite) {
        return known == null
                ? new ModelEntry(id, providerId, null, null, 0, favorite)
                : new ModelEntry(id, providerId, known.displayName(), known.contextWindow(), known.created(), favorite,
                        known.inputModalities(), known.outputModalities(),
                        known.supportsTools(), known.pricing(), known.scores());
    }
}
