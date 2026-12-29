package ai.agent.persistence;

import ai.agent.support.PostgresTestDatabase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Each test has its own database in the shared container, so the extension is really absent at the start. */
@Testcontainers(disabledWithoutDocker = true)
class KnowledgeMigrationTest {

    private final PostgreSQLContainer server = PostgresTestDatabase.container();
    private final String name = "k" + UUID.randomUUID().toString().replace("-", "");
    private JdbcClient admin;

    @BeforeEach
    void createDatabase() {
        client(server.getDatabaseName()).sql("CREATE DATABASE " + name).update();
        admin = client(name);
    }

    @AfterEach
    void dropDatabase() {
        client(server.getDatabaseName()).sql("DROP DATABASE " + name + " WITH (FORCE)").update();
        client(server.getDatabaseName()).sql("DROP ROLE IF EXISTS " + name).update();
    }

    @Test
    void createsTheTablesInADatabaseAlreadyMigratedAndWithData() {
        Flyway.configure().dataSource(source(name)).locations("classpath:db/migration").load().migrate();
        admin.sql("INSERT INTO provider_keys (provider_id, encrypted_key, updated_at) VALUES ('openai', 'x', 1)").update();

        try (PostgresDatabase db = open(server.getUsername(), server.getPassword())) {
            assertThat(db.knowledge().available()).isTrue();
            assertThat(tables()).containsExactly("knowledge_bases", "knowledge_chunks", "knowledge_documents", "knowledge_files");
            assertThat(history()).containsExactly("0 BASELINE", "1 SQL", "2 SQL", "3 SQL");
            assertThat(db.jdbc().sql("SELECT count(*) FROM provider_keys").query(Long.class).single()).isEqualTo(1);
        }
    }

    @Test
    void aSecondStartMigratesNothing() {
        open(server.getUsername(), server.getPassword()).close();
        try (PostgresDatabase db = open(server.getUsername(), server.getPassword())) {
            assertThat(db.knowledge().available()).isTrue();
            assertThat(history()).containsExactly("0 BASELINE", "1 SQL", "2 SQL", "3 SQL");
        }
    }

    @Test
    void theDocumentsAlreadyThereAreNotVideos() {
        try (PostgresDatabase db = open(server.getUsername(), server.getPassword())) {
            db.jdbc().sql("ALTER TABLE knowledge_files DROP COLUMN source_url, DROP COLUMN source_id, DROP COLUMN source_language, "
                    + "DROP COLUMN fetch_run_id").update();
            db.jdbc().sql("DELETE FROM " + KnowledgeMigration.HISTORY + " WHERE version = '3'").update();
            db.jdbc().sql("""
                    INSERT INTO knowledge_files (id, name, mime_type, size, bytes, origin, created_at)
                    VALUES ('file-1', 'a.txt', 'text/plain', 2, 'oi', 'panel', 1)
                    """).update();
        }
        try (PostgresDatabase db = open(server.getUsername(), server.getPassword())) {
            assertThat(history()).endsWith("3 SQL");
            var file = new PostgresKnowledgeStore(db).file("file-1").orElseThrow();
            assertThat(file.video()).isNull();
            assertThat(file.waitsForText()).isFalse();
        }
    }

    @Test
    void withoutPermissionTheServerStartsAndTheNextStartAfterTheAdministratorWorks() {
        admin.sql("CREATE ROLE " + name + " LOGIN PASSWORD 'secret'").update();
        admin.sql("GRANT ALL ON SCHEMA public TO " + name).update();

        try (PostgresDatabase db = open(name, "secret")) {
            assertThat(db.knowledge().available()).isFalse();
            assertThat(db.knowledge().reason()).contains("CREATE EXTENSION vector;");
            assertThat(tables()).isEmpty();
            assertThat(db.jdbc().sql("SELECT count(*) FROM assistants").query(Long.class).single()).isZero();
        }

        admin.sql("CREATE EXTENSION vector").update();
        try (PostgresDatabase db = open(name, "secret")) {
            assertThat(db.knowledge().available()).isTrue();
            assertThat(tables()).hasSize(4);
        }
    }

    @Test
    void aPlainPostgresStartsWithoutTheBases() {
        try (PostgreSQLContainer plain = new PostgreSQLContainer("postgres:16-alpine")) {
            plain.start();
            try (PostgresDatabase db = new PostgresDatabase(new DatabaseUrl(plain.getJdbcUrl(), plain.getUsername(),
                    plain.getPassword(), "masked"))) {
                assertThat(db.knowledge().available()).isFalse();
                assertThat(db.knowledge().reason()).contains("does not have the extension 'vector'");
                assertThat(db.jdbc().sql("SELECT count(*) FROM assistants").query(Long.class).single()).isZero();
            }
        }
    }

    private PostgresDatabase open(String user, String password) {
        return new PostgresDatabase(new DatabaseUrl(url(name), user, password, "masked"));
    }

    private List<String> tables() {
        return admin.sql("SELECT tablename FROM pg_tables WHERE tablename LIKE 'knowledge%' ORDER BY 1").query(String.class).list();
    }

    private List<String> history() {
        return admin.sql("SELECT version || ' ' || type FROM " + KnowledgeMigration.HISTORY + " WHERE success ORDER BY installed_rank")
                .query(String.class).list();
    }

    private JdbcClient client(String database) {
        return JdbcClient.create(source(database));
    }

    private PGSimpleDataSource source(String database) {
        PGSimpleDataSource source = new PGSimpleDataSource();
        source.setUrl(url(database));
        source.setUser(server.getUsername());
        source.setPassword(server.getPassword());
        return source;
    }

    private String url(String database) {
        return "jdbc:postgresql://" + server.getHost() + ":" + server.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT) + "/" + database;
    }
}
