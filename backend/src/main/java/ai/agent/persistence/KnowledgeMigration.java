package ai.agent.persistence;

import ai.agent.knowledge.KnowledgeAvailability;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;

/**
 * The tables of the knowledge bases, apart from the main migration because they need the extension "vector". Whatever
 * is missing, the server starts: the bases stay unavailable, and the next start tries again.
 */
@Slf4j
final class KnowledgeMigration {

    static final String HISTORY = "flyway_knowledge_history";

    private KnowledgeMigration() {}

    static KnowledgeAvailability run(DataSource dataSource, JdbcClient jdbc) {
        KnowledgeAvailability result = migrate(dataSource, jdbc);
        if (result.available()) {
            log.info("Knowledge bases: available (pgvector)");
        } else {
            log.warn("Knowledge bases: unavailable. {}", result.reason());
        }
        return result;
    }

    private static KnowledgeAvailability migrate(DataSource dataSource, JdbcClient jdbc) {
        try {
            if (!exists(jdbc, "SELECT count(*) FROM pg_extension WHERE extname = 'vector'")) {
                if (!exists(jdbc, "SELECT count(*) FROM pg_available_extensions WHERE name = 'vector'")) {
                    return new KnowledgeAvailability("The PostgreSQL server does not have the extension 'vector' (pgvector). "
                            + "Install it, or use an image that has it, such as pgvector/pgvector:pg17, and restart the server.");
                }
                try {
                    jdbc.sql("CREATE EXTENSION IF NOT EXISTS vector").update();
                } catch (DataAccessException e) {
                    log.debug("Could not create the extension 'vector'", e);
                    return new KnowledgeAvailability("The database user could not create the extension 'vector'. "
                            + "An administrator must run CREATE EXTENSION vector; in this database, and then restart the server.");
                }
            }
            // The schema always has the tables of the main migration, so this history starts from a baseline; it is 0
            // because the default (1) would mark V1 as applied without running it.
            Flyway.configure().dataSource(dataSource).locations("classpath:db/knowledge").table(HISTORY)
                    .baselineOnMigrate(true).baselineVersion("0").load().migrate();
            return KnowledgeAvailability.ready();
        } catch (RuntimeException e) {
            log.warn("The migration of the knowledge bases failed", e);
            return new KnowledgeAvailability("The tables of the knowledge bases could not be created: see the server log.");
        }
    }

    private static boolean exists(JdbcClient jdbc, String count) {
        return jdbc.sql(count).query(Long.class).single() > 0;
    }
}
