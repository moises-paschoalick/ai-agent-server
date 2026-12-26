package ai.agent.llm.keys;

import ai.agent.common.AtomicJsonFile;
import tools.jackson.core.type.TypeReference;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.TreeMap;

/** Keys in {@code <agent.data-dir>/provider-keys.json}, each one encrypted. */
public class InMemoryProviderKeyStore implements ProviderKeyStore {

    public static final String FILE_NAME = "provider-keys.json";
    private static final TypeReference<Map<String, Entry>> MAP = new TypeReference<>() {};

    public record Entry(String encryptedKey, long updatedAt) {}

    private final Map<String, Entry> keys = new TreeMap<>();
    private final AtomicJsonFile file;

    public InMemoryProviderKeyStore(String dataDir, Clock clock) {
        this.file = new AtomicJsonFile(Path.of(dataDir).resolve(FILE_NAME), clock);
        file.read(MAP).ifPresent(keys::putAll);
    }

    @Override
    public synchronized Map<String, String> all() {
        Map<String, String> result = new TreeMap<>();
        keys.forEach((id, entry) -> result.put(id, entry.encryptedKey()));
        return result;
    }

    /** Each key with when it was saved, for the import into PostgreSQL. */
    public synchronized Map<String, Entry> entries() {
        return new TreeMap<>(keys);
    }

    @Override
    public synchronized void save(String providerId, String encryptedKey, long updatedAt) {
        keys.put(providerId, new Entry(encryptedKey, updatedAt));
        file.write(new TreeMap<>(keys));
    }

    @Override
    public synchronized boolean delete(String providerId) {
        if (keys.remove(providerId) == null) {
            return false;
        }
        file.write(new TreeMap<>(keys));
        return true;
    }
}
