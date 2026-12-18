package ai.agent.flows;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * One small pool per Postgres connection, created on first use and kept, and a separate one-connection pool for the
 * table viewer, so a heavy query there never takes the connections of the runs and its session state never reaches a
 * node. Editing or deleting the connection closes both; the shutdown closes them all. The password is decrypted only
 * to build a pool.
 */
@Slf4j
public class PostgresPools implements AutoCloseable {

    static final int POOL_SIZE = 2;
    static final long CONNECT_TIMEOUT_MS = 5_000;
    static final int VIEWER_POOL_SIZE = 1;
    static final long VIEWER_MAX_LIFETIME_MS = 5 * 60_000;
    private static final String VIEWER = "viewer:";
    /** Every transaction of a viewer connection starts read-only, besides the read-only transaction of each query. */
    static final String VIEWER_SESSION_SQL = "SET default_transaction_read_only = on";

    private record Entry(long updatedAt, HikariDataSource pool) {}

    private final Map<String, Entry> pools = new HashMap<>();

    /** The pool of {@code connection}; {@code password} is used only when the pool has to be created. */
    public synchronized HikariDataSource pool(FlowConnection connection, String password) {
        return cachedPool(connection.id(), connection, () -> config(connection, password));
    }

    /** The table viewer's pool of {@code connection}, apart from the nodes' one. */
    public synchronized HikariDataSource viewerPool(FlowConnection connection, String password) {
        return cachedPool(VIEWER + connection.id(), connection, () -> {
            HikariConfig config = config(connection, password);
            config.setPoolName("viewer-" + connection.id());
            config.setMaximumPoolSize(VIEWER_POOL_SIZE);
            config.setMaxLifetime(VIEWER_MAX_LIFETIME_MS);
            config.setConnectionInitSql(VIEWER_SESSION_SQL);
            return config;
        });
    }

    private HikariDataSource cachedPool(String key, FlowConnection connection, java.util.function.Supplier<HikariConfig> config) {
        Entry entry = pools.get(key);
        if (entry != null && entry.updatedAt() == connection.updatedAt() && !entry.pool().isClosed()) {
            return entry.pool();
        }
        close(key);
        HikariDataSource pool = new HikariDataSource(config.get());
        pools.put(key, new Entry(connection.updatedAt(), pool));
        return pool;
    }

    /** A connection outside the cache, for the connection test: closed by the caller. */
    public static HikariDataSource single(FlowConnection connection, String password) {
        HikariConfig config = config(connection, password);
        config.setMaximumPoolSize(1);
        config.setInitializationFailTimeout(CONNECT_TIMEOUT_MS); // fails here, with the cause, instead of on first use
        return new HikariDataSource(config);
    }

    /** Closes the node pool and the viewer pool of the connection. */
    public synchronized void evict(String connectionId) {
        close(connectionId);
        close(VIEWER + connectionId);
    }

    private void close(String key) {
        Entry entry = pools.remove(key);
        if (entry != null) {
            entry.pool().close();
        }
    }

    synchronized boolean cached(String connectionId) {
        Entry entry = pools.get(connectionId);
        return entry != null && !entry.pool().isClosed();
    }

    synchronized boolean viewerCached(String connectionId) {
        Entry entry = pools.get(VIEWER + connectionId);
        return entry != null && !entry.pool().isClosed();
    }

    @Override
    public synchronized void close() {
        pools.values().forEach(e -> e.pool().close());
        pools.clear();
    }

    /**
     * stringtype=unspecified: text parameters are typed by the server, so ":id" works on an integer column too.
     * prepareThreshold=0 behind a pooler in transaction mode: no server-side prepared statements, which the pooler
     * would send to another backend.
     */
    static String jdbcUrl(FlowConnection.Postgres p) {
        String host = p.host().contains(":") && !p.host().startsWith("[") ? "[" + p.host() + "]" : p.host();
        return "jdbc:postgresql://" + host + ":" + p.port() + "/" + URLEncoder.encode(p.database(), StandardCharsets.UTF_8)
                + "?sslmode=" + p.sslMode().jdbc() + "&ApplicationName=agent-server-flows&stringtype=unspecified"
                + (p.transactionPooler() ? "&prepareThreshold=0" : "");
    }

    private static HikariConfig config(FlowConnection connection, String password) {
        FlowConnection.Postgres p = connection.postgres();
        HikariConfig config = new HikariConfig();
        config.setPoolName("flow-" + connection.id());
        config.setJdbcUrl(jdbcUrl(p));
        config.setUsername(p.username());
        config.setPassword(password);
        config.setMaximumPoolSize(POOL_SIZE);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(CONNECT_TIMEOUT_MS);
        config.setInitializationFailTimeout(-1);
        return config;
    }
}
