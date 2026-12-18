package ai.agent.flows;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * One small pool per Postgres connection, created on first use and kept. Editing or deleting the connection closes
 * its pool; the shutdown closes them all. The password is decrypted only to build the pool.
 */
@Slf4j
public class PostgresPools implements AutoCloseable {

    static final int POOL_SIZE = 2;
    static final long CONNECT_TIMEOUT_MS = 5_000;

    private record Entry(long updatedAt, HikariDataSource pool) {}

    private final Map<String, Entry> pools = new HashMap<>();

    /** The pool of {@code connection}; {@code password} is used only when the pool has to be created. */
    public synchronized HikariDataSource pool(FlowConnection connection, String password) {
        Entry entry = pools.get(connection.id());
        if (entry != null && entry.updatedAt() == connection.updatedAt() && !entry.pool().isClosed()) {
            return entry.pool();
        }
        evict(connection.id());
        HikariDataSource pool = new HikariDataSource(config(connection, password));
        pools.put(connection.id(), new Entry(connection.updatedAt(), pool));
        return pool;
    }

    /** A connection outside the cache, for the connection test: closed by the caller. */
    public static HikariDataSource single(FlowConnection connection, String password) {
        HikariConfig config = config(connection, password);
        config.setMaximumPoolSize(1);
        config.setInitializationFailTimeout(CONNECT_TIMEOUT_MS); // fails here, with the cause, instead of on first use
        return new HikariDataSource(config);
    }

    public synchronized void evict(String connectionId) {
        Entry entry = pools.remove(connectionId);
        if (entry != null) {
            entry.pool().close();
        }
    }

    synchronized boolean cached(String connectionId) {
        Entry entry = pools.get(connectionId);
        return entry != null && !entry.pool().isClosed();
    }

    @Override
    public synchronized void close() {
        pools.values().forEach(e -> e.pool().close());
        pools.clear();
    }

    private static HikariConfig config(FlowConnection connection, String password) {
        FlowConnection.Postgres p = connection.postgres();
        HikariConfig config = new HikariConfig();
        config.setPoolName("flow-" + connection.id());
        String host = p.host().contains(":") && !p.host().startsWith("[") ? "[" + p.host() + "]" : p.host();
        // stringtype=unspecified: text parameters are typed by the server, so ":id" works on an integer column too
        config.setJdbcUrl("jdbc:postgresql://" + host + ":" + p.port() + "/" + URLEncoder.encode(p.database(), StandardCharsets.UTF_8)
                + "?sslmode=" + p.sslMode().jdbc() + "&ApplicationName=agent-server-flows&stringtype=unspecified");
        config.setUsername(p.username());
        config.setPassword(password);
        config.setMaximumPoolSize(POOL_SIZE);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(CONNECT_TIMEOUT_MS);
        config.setInitializationFailTimeout(-1);
        return config;
    }
}
