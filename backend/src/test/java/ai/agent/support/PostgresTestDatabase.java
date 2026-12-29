package ai.agent.support;

import ai.agent.persistence.DatabaseUrl;
import ai.agent.persistence.PostgresDatabase;
import org.springframework.dao.PessimisticLockingFailureException;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * One PostgreSQL container (with pgvector, as in the compose) for the whole test run, started on
 * first use; Ryuk removes it at the end. Test classes using it are marked
 * {@code @Testcontainers(disabledWithoutDocker = true)}, so they are skipped without Docker.
 */
public final class PostgresTestDatabase {

    public static final DockerImageName IMAGE =
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres");

    private static PostgreSQLContainer container;
    private static PostgresDatabase database;

    private PostgresTestDatabase() {}

    public static synchronized PostgreSQLContainer container() {
        if (container == null) {
            container = new PostgreSQLContainer(IMAGE);
            container.start();
        }
        return container;
    }

    /** {@code postgresql://user:password@host:port/db}, as Railway gives it. */
    public static String url() {
        PostgreSQLContainer c = container();
        return "postgresql://" + c.getUsername() + ":" + c.getPassword() + "@" + c.getHost() + ":"
                + c.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT) + "/" + c.getDatabaseName();
    }

    /** The shared, migrated database with every table emptied. */
    public static synchronized PostgresDatabase fresh() {
        PostgresDatabase db = shared();
        truncate(db);
        return db;
    }

    /** The shared, migrated database as it is (a store opened on it sees what the last one wrote). */
    public static synchronized PostgresDatabase shared() {
        if (database == null) {
            database = new PostgresDatabase(DatabaseUrl.parse(url()));
        }
        return database;
    }

    /**
     * Empties every table. The background work of a cached Spring context may be reading them, which
     * PostgreSQL can end as a deadlock: nothing was emptied then, so it is safe to try again.
     */
    public static void truncate(PostgresDatabase db) {
        for (int attempt = 1; ; attempt++) {
            try {
                db.jdbc().sql("TRUNCATE assistants, tools, threads, messages, media, runs, audit_events, channels, channel_contacts, channel_messages, flows, flow_connections, flow_executions, mcp_servers, provider_keys, knowledge_bases, knowledge_files RESTART IDENTITY CASCADE").update();
                return;
            } catch (PessimisticLockingFailureException e) {
                if (attempt == 5) {
                    throw e;
                }
            }
        }
    }
}
