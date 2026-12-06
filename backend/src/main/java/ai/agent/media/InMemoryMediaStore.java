package ai.agent.media;

import ai.agent.common.Ids;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Media kept in memory (lost on restart, like the conversations of the memory store). */
public class InMemoryMediaStore implements MediaStore {

    private final Map<String, MediaContent> byId = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> byThread = new ConcurrentHashMap<>();
    private final Clock clock;

    public InMemoryMediaStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public MediaItem save(String threadId, MediaKind kind, String mimeType, byte[] bytes) {
        MediaItem item = new MediaItem(Ids.newId("med_"), threadId, kind, mimeType, bytes.length,
                clock.instant().getEpochSecond());
        byId.put(item.id(), new MediaContent(item, bytes.clone()));
        byThread.compute(threadId, (thread, ids) -> {
            Set<String> all = ids == null ? ConcurrentHashMap.newKeySet() : ids;
            all.add(item.id());
            return all;
        });
        return item;
    }

    @Override
    public Optional<MediaContent> find(String id) {
        return Optional.ofNullable(byId.get(id)).map(c -> new MediaContent(c.item(), c.bytes().clone()));
    }

    @Override
    public void delete(String id) {
        MediaContent removed = byId.remove(id);
        if (removed != null) {
            byThread.computeIfPresent(removed.item().threadId(), (thread, ids) -> {
                ids.remove(id);
                return ids.isEmpty() ? null : ids;
            });
        }
    }

    @Override
    public void deleteThread(String threadId) {
        Set<String> ids = byThread.remove(threadId);
        if (ids != null) {
            ids.forEach(byId::remove);
        }
    }
}
