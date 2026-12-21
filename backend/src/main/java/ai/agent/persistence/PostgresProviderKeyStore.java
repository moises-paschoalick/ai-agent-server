package ai.agent.persistence;

import ai.agent.llm.keys.ProviderKeyStore;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Map;
import java.util.TreeMap;

/** Keys in {@code provider_keys}, each one encrypted. */
public class PostgresProviderKeyStore implements ProviderKeyStore {

    private final JdbcClient jdbc;

    public PostgresProviderKeyStore(PostgresDatabase database) {
        this.jdbc = database.jdbc();
    }

    @Override
    public Map<String, String> all() {
        Map<String, String> result = new TreeMap<>();
        jdbc.sql("SELECT provider_id, encrypted_key FROM provider_keys")
                .query(rs -> {
                    result.put(rs.getString(1), rs.getString(2));
                });
        return result;
    }

    @Override
    public void save(String providerId, String encryptedKey, long updatedAt) {
        jdbc.sql("""
                INSERT INTO provider_keys (provider_id, encrypted_key, updated_at) VALUES (?, ?, ?)
                ON CONFLICT (provider_id) DO UPDATE SET encrypted_key = EXCLUDED.encrypted_key, updated_at = EXCLUDED.updated_at
                """).params(providerId, encryptedKey, updatedAt).update();
    }

    @Override
    public boolean delete(String providerId) {
        return jdbc.sql("DELETE FROM provider_keys WHERE provider_id = ?").param(providerId).update() > 0;
    }
}
