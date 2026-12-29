package ai.agent.persistence;

import ai.agent.mcp.InMemoryMcpServerStore;
import ai.agent.mcp.McpServer;
import ai.agent.mcp.McpServerStore;
import ai.agent.mcp.McpTool;
import ai.agent.support.PostgresTestDatabase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class PostgresMcpServerStoreTest {

    @TempDir
    Path dir;
    private PostgresDatabase database;

    @BeforeEach
    void emptyDatabase() {
        database = PostgresTestDatabase.fresh();
    }

    private static McpServer server(String id, String name) {
        return new McpServer(id, name, "https://shop.example/mcp", McpServer.Auth.HEADER, "X-Key", "ENCRYPTED",
                List.of(new McpTool("search", "d", Map.of("type", "object", "properties", Map.of("q", Map.of("anyOf",
                        List.of(Map.of("type", "string"), Map.of("type", "null"))))), true, null)), 3, 1, 2);
    }

    private static void contract(McpServerStore store) {
        store.save(server("mcps_1", "Shop"));
        store.save(server("mcps_2", "Other"));
        store.save(server("mcps_1", "Renamed"));
        assertThat(store.list()).containsExactly(server("mcps_1", "Renamed"), server("mcps_2", "Other"));
        assertThat(store.delete("mcps_2")).isTrue();
        assertThat(store.delete("mcps_2")).isFalse();
        assertThat(store.find("mcps_2")).isEmpty();
    }

    @Test
    void keepsTheServersAfterARestart() {
        contract(new PostgresMcpServerStore(database));
        assertThat(new PostgresMcpServerStore(database).find("mcps_1")).contains(server("mcps_1", "Renamed"));

        contract(new InMemoryMcpServerStore(dir.toString(), Clock.systemUTC()));
        assertThat(new InMemoryMcpServerStore(dir.toString(), Clock.systemUTC()).find("mcps_1")).contains(server("mcps_1", "Renamed"));
    }

    @Test
    void theFileIsImportedOnce() {
        new InMemoryMcpServerStore(dir.toString(), Clock.systemUTC()).save(server("mcps_1", "Shop"));
        new FileImporter(database, dir.toString(), Clock.systemUTC()).importIfEmpty();
        assertThat(new PostgresMcpServerStore(database).list()).containsExactly(server("mcps_1", "Shop"));
    }

    @Test
    void theMigrationKeepsTheDataOfThePreviousVersion() {
        var container = PostgresTestDatabase.container();
        String name = "m" + UUID.randomUUID().toString().replace("-", "");
        database.jdbc().sql("CREATE DATABASE " + name).update();
        try {
            PGSimpleDataSource source = new PGSimpleDataSource();
            source.setServerNames(new String[]{container.getHost()});
            source.setPortNumbers(new int[]{container.getMappedPort(5432)});
            source.setDatabaseName(name);
            source.setUser(container.getUsername());
            source.setPassword(container.getPassword());
            Flyway.configure().dataSource(source).locations("classpath:db/migration").target("8").load().migrate();
            JdbcClient jdbc = JdbcClient.create(source);
            jdbc.sql("INSERT INTO provider_keys (provider_id, encrypted_key, updated_at) VALUES ('openai', 'x', 1)").update();

            Flyway.configure().dataSource(source).locations("classpath:db/migration").load().migrate();

            assertThat(jdbc.sql("SELECT count(*) FROM provider_keys").query(Long.class).single()).isEqualTo(1);
            assertThat(jdbc.sql("SELECT count(*) FROM mcp_servers").query(Long.class).single()).isZero();
        } finally {
            database.jdbc().sql("DROP DATABASE " + name + " WITH (FORCE)").update();
        }
    }
}
