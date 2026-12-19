package ai.agent.flows;

import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The shared execution of the Postgres node and the table viewer: values, cuts and read-only. */
@Testcontainers(disabledWithoutDocker = true)
class PostgresQueryTest {

    private static final Object[] NONE = new Object[0];
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private Connection c;

    @BeforeEach
    void setUp() throws SQLException {
        PostgreSQLContainer container = PostgresTestDatabase.container();
        c = DriverManager.getConnection(container.getJdbcUrl() + (container.getJdbcUrl().contains("?") ? "&" : "?") + "stringtype=unspecified",
                container.getUsername(), container.getPassword());
        try (Statement s = c.createStatement()) {
            s.execute("DROP TABLE IF EXISTS pq_cells");
            s.execute("CREATE TABLE pq_cells (id int PRIMARY KEY, long_text text, data jsonb, raw bytea)");
            s.execute("INSERT INTO pq_cells VALUES (1, repeat('a', 50000), '{\"a\":1}', '\\x0102'), (2, 'short', null, null)");
        }
    }

    @AfterEach
    void tearDown() throws SQLException {
        // What Hikari does when a pooled connection comes back: end the query's transaction, or the DROP below is
        // rolled back on close and pq_cells stays in the shared database, where Flyway then refuses to migrate
        if (!c.getAutoCommit()) {
            c.rollback();
            c.setAutoCommit(true);
        }
        c.setReadOnly(false);
        try (Statement s = c.createStatement()) {
            s.execute("DROP TABLE IF EXISTS pq_cells");
        }
        c.close();
    }

    private static PostgresQuery.Options viewer(int maxRows, long maxBytes) {
        return new PostgresQuery.Options(true, TIMEOUT, maxRows, 10_000, maxBytes, true, false);
    }

    @Test
    void theViewerCutsLongCellsAndNamesThem() throws SQLException {
        PostgresQuery.Result r = PostgresQuery.run(c, "select * from pq_cells order by id", NONE, viewer(1000, 0));

        assertThat(r.rows().get(0).get("long_text").asString()).hasSize(10_000);
        assertThat(r.truncatedCells()).containsExactly(new PostgresQuery.Cell(0, "long_text"));
        assertThat(r.rows().get(1).get("long_text").asString()).isEqualTo("short");
        assertThat(r.truncated()).isFalse();
    }

    @Test
    void jsonComesAsAnObjectAndByteaAsBase64() throws SQLException {
        PostgresQuery.Result r = PostgresQuery.run(c, "select data, raw from pq_cells where id = ?", new Object[]{"1"}, viewer(1000, 0));

        assertThat(r.rows().get(0).get("data").isObject()).isTrue();
        assertThat(r.rows().get(0).get("data").get("a").asInt()).isEqualTo(1);
        assertThat(r.rows().get(0).get("raw").asString()).isEqualTo("AQI=");
        assertThat(r.columns()).containsExactly("data", "raw");
    }

    @Test
    void theNodeKeepsWholeCells() throws SQLException {
        PostgresQuery.Result r = PostgresQuery.run(c, "select long_text from pq_cells where id = 1", NONE,
                PostgresQuery.Options.node(true, TIMEOUT, 1000));

        assertThat(r.rows().get(0).get("long_text").asString()).hasSize(50_000);
        assertThat(r.truncatedCells()).isEmpty();
    }

    @Test
    void rowsStopAtTheByteLimit() throws SQLException {
        PostgresQuery.Result r = PostgresQuery.run(c, "select g as n, repeat('x', 100) as pad from generate_series(1, 1000) g", NONE,
                viewer(1000, 2_000));

        assertThat(r.truncated()).isTrue();
        assertThat(r.rows().size()).isBetween(1, 20);
        assertThat(r.rows().toString().length()).isLessThanOrEqualTo(2_000);
    }

    @Test
    void rowsStopAtTheRowLimit() throws SQLException {
        PostgresQuery.Result r = PostgresQuery.run(c, "select g from generate_series(1, 5000) g", NONE, viewer(1000, 0));

        assertThat(r.rows().size()).isEqualTo(1000);
        assertThat(r.truncated()).isTrue();
    }

    @Test
    void repeatedLabelsGetASuffixInTheViewer() throws SQLException {
        PostgresQuery.Result r = PostgresQuery.run(c, "select 1 as id, 2 as id, 3 as id", NONE, viewer(10, 0));

        assertThat(r.columns()).containsExactly("id", "id_2", "id_3");
        assertThat(r.rows().get(0).get("id_2").asInt()).isEqualTo(2);
    }

    @Test
    void aWriteInReadOnlyFailsAndChangesNothing() throws SQLException {
        assertThatThrownBy(() -> PostgresQuery.run(c, "with x as (delete from pq_cells returning *) select * from x", NONE, viewer(10, 0)))
                .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("25006"));

        assertThat(PostgresQuery.run(c, "select count(*)::int as n from pq_cells", NONE, viewer(10, 0)).rows().get(0).get("n").asInt())
                .isEqualTo(2);
    }
}
