package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;

/**
 * Chat models published by each active provider, cached per provider. A listing waits at most
 * {@code agent.llm.discovery.timeout} for all providers together; a provider that fails or is too
 * slow contributes nothing (its declared models stand in), and a slow query keeps running and fills
 * the cache for the next listing. Only one query per provider runs at a time.
 */
@Slf4j
@Component
public class ModelDiscovery {

    private final Map<String, ModelLister> listers;
    private final AgentLlmProperties.Discovery settings;
    private final LongSupplier clock;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    /** Cached list of one provider; guarded by its own monitor. */
    private static final class Entry {
        List<DiscoveredModel> models = List.of();
        long expiresAt = Long.MIN_VALUE;
        CompletableFuture<List<DiscoveredModel>> inFlight;
    }

    @Autowired
    public ModelDiscovery(AgentLlmProperties properties, ProviderRegistry registry) {
        this(registry.modelListers(), properties.discovery(), System::currentTimeMillis);
    }

    /** {@code clock} in milliseconds. */
    ModelDiscovery(Map<String, ModelLister> listers, AgentLlmProperties.Discovery settings, LongSupplier clock) {
        this.listers = new TreeMap<>(listers);
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Discovered chat models by provider id, in provider id order. Providers that failed, are still
     * answering after the timeout without a previous list, or have discovery off are absent or empty.
     */
    public Map<String, List<DiscoveredModel>> models() {
        Map<String, List<DiscoveredModel>> result = new TreeMap<>();
        Map<String, CompletableFuture<List<DiscoveredModel>>> waiting = new TreeMap<>();
        long now = clock.getAsLong();
        listers.forEach((id, lister) -> {
            Entry entry = entries.computeIfAbsent(id, k -> new Entry());
            synchronized (entry) {
                if (now < entry.expiresAt) {
                    result.put(id, entry.models);
                    return;
                }
                CompletableFuture<List<DiscoveredModel>> query = entry.inFlight;
                if (query == null) {
                    query = CompletableFuture.supplyAsync(() -> fetch(id, lister), executor);
                    entry.inFlight = query;
                    // may run right here when the query already finished: it clears inFlight
                    query.whenComplete((models, error) -> store(entry, models));
                }
                waiting.put(id, query);
            }
        });

        long deadline = System.nanoTime() + settings.timeout().toNanos();
        waiting.forEach((id, query) -> {
            List<DiscoveredModel> models;
            try {
                models = query.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            } catch (TimeoutException e) {
                log.warn("Model discovery of provider '{}' is taking longer than {}; listing without it", id, settings.timeout());
                Entry entry = entries.get(id);
                synchronized (entry) {
                    models = entry.models; // the previous list, if any
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                models = List.of();
            } catch (ExecutionException e) {
                models = List.of();
            }
            result.put(id, models == null ? List.of() : models);
        });
        return result;
    }

    /** The model from the cached list of its provider, without querying; null when not known yet. */
    public DiscoveredModel cached(String providerId, String name) {
        Entry entry = entries.get(providerId);
        if (entry == null) {
            return null;
        }
        synchronized (entry) {
            return entry.models.stream().filter(m -> m.name().equals(name)).findFirst().orElse(null);
        }
    }

    /** Chat models of one provider, or null when the query failed (already logged, without secrets). */
    private List<DiscoveredModel> fetch(String id, ModelLister lister) {
        try {
            return lister.listModels().stream().filter(DiscoveredModel::chat).toList();
        } catch (ModelListException e) {
            log.warn("Model discovery of provider '{}' failed: {}", id, e.getMessage());
        } catch (RuntimeException e) {
            // other clients may put the key in their messages (e.g. a query parameter): type only
            log.warn("Model discovery of provider '{}' failed: {}", id, e.getClass().getSimpleName());
        }
        return null;
    }

    private void store(Entry entry, List<DiscoveredModel> models) {
        synchronized (entry) {
            long now = clock.getAsLong();
            if (models != null) {
                entry.models = models;
                entry.expiresAt = now + settings.ttl().toMillis();
            } else {
                entry.models = List.of();
                entry.expiresAt = now + settings.failureTtl().toMillis();
            }
            entry.inFlight = null;
        }
    }

    @PreDestroy
    void close() {
        executor.shutdownNow();
    }
}
