package ai.agent.llm.keys;

import java.util.Map;

/** Provider API keys saved from the playground, encrypted with the secrets key: provider id -> encrypted key. */
public interface ProviderKeyStore {

    Map<String, String> all();

    void save(String providerId, String encryptedKey, long updatedAt);

    boolean delete(String providerId);
}
