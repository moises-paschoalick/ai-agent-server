package ai.agent.flows;

import ai.agent.errors.ValidationException;
import ai.agent.security.SecretCipher;
import ai.agent.support.PostgresTestDatabase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Set;

import static ai.agent.flows.TestFlows.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
class PostgresNodeTest {

    private static final String SHOP = "flows_shop";

    @TempDir
    Path dir;

    private PostgreSQLContainer container;
    private PostgresPools pools;
    private FlowConnectionService connections;
    private InMemoryFlowConnectionStore store;
    private FlowExecutor executor;
    private FlowConnection shop;

    @BeforeEach
    void setUp() throws SQLException {
        container = PostgresTestDatabase.container();
        try (Connection c = admin(container.getDatabaseName()); Statement s = c.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS " + SHOP + " WITH (FORCE)");
            s.execute("CREATE DATABASE " + SHOP);
        }
        try (Connection c = admin(SHOP); Statement s = c.createStatement()) {
            s.execute("""
                    CREATE TABLE pedidos (id text PRIMARY KEY, status text, total numeric(12,2), criado timestamptz, extra jsonb,
                                          tags text[], qtds int[], dia date, foto bytea);
                    INSERT INTO pedidos VALUES
                      ('1', 'enviado', 1234567890.12, '2026-03-01T10:15:30Z', '{"gift": true}', '{a,b}', '{1,2}', '2026-03-01', '\\x0102'),
                      ('2', 'pago', 10.50, '2026-03-02T00:00:00Z', null, null, null, null, null),
                      ('3', 'pago', 7, null, null, null, null, null, null);
                    """);
        }
        settings(FlowSettings.defaults().postgresStatementTimeout(), 1000, ServerDatabase.none());
    }

    private void settings(Duration statementTimeout, int maxRows, ServerDatabase server) {
        FlowSettings d = FlowSettings.defaults();
        FlowSettings settings = new FlowSettings(true, Set.of(), d.env(), d.executionRetention(), 20, Duration.ofSeconds(30), 200,
                d.maxMsgBytes(), d.httpMaxBytes(), d.httpTimeout(), statementTimeout, maxRows, d.memoryExecutions());
        if (pools != null) {
            pools.close();
        }
        pools = new PostgresPools();
        store = new InMemoryFlowConnectionStore(dir.toString(), Clock.systemUTC());
        connections = new FlowConnectionService(store, new InMemoryFlowStore(dir.toString(), Clock.systemUTC()),
                new SecretCipher(Base64.getEncoder().encodeToString(new byte[32])), new FlowHttpClient(settings), settings, Clock.systemUTC(),
                server, pools);
        executor = new FlowExecutor(registry(new PostgresNode(connections, pools, settings)), settings, expressions(), Clock.systemUTC());
        shop = store.list().stream().filter(c -> c.name().equals("shop")).findFirst()
                .orElseGet(() -> connections.create(request("shop", SHOP, container.getPassword())));
    }

    @AfterEach
    void tearDown() {
        pools.close();
    }

    private Connection admin(String database) throws SQLException {
        return DriverManager.getConnection("jdbc:postgresql://" + container.getHost() + ":" + container.getMappedPort(5432) + "/" + database,
                container.getUsername(), container.getPassword());
    }

    private FlowConnectionViews.Request request(String name, String database, String password) {
        return new FlowConnectionViews.Request(name, "postgres", null, new FlowConnectionViews.PostgresRequest(container.getHost(),
                container.getMappedPort(5432), database, container.getUsername(), password, "disable", null, null));
    }

    private FlowRun run(String config) {
        return run(config, "{\"id\":\"1\"}");
    }

    private FlowRun run(String config, String args) {
        FlowGraph g = graph("get_order", List.of(nodeWithErrorPort("pg", "postgres", config), node("out", "tool-output", "{\"path\":\"msg\"}"),
                        node("err", "tool-output", "{\"path\":\"msg.error\"}")),
                List.of(edge("trigger", "0", "pg"), edge("pg", "0", "out"), edge("pg", "error", "err")));
        new FlowGraphValidator(executor.registry(), expressions()).validate(g);
        return executor.execute(g, json(args), () -> false, s -> s);
    }

    private String config(String sql, String params, Boolean readOnly) {
        return "{\"connection\":\"" + shop.id() + "\",\"sql\":\"" + sql + "\"" + (params == null ? "" : ",\"params\":" + params)
                + (readOnly == null ? "" : ",\"read_only\":" + readOnly) + "}";
    }

    private long count() throws SQLException {
        try (Connection c = admin(SHOP); Statement s = c.createStatement(); var rs = s.executeQuery("select count(*) from pedidos")) {
            rs.next();
            return rs.getLong(1);
        }
    }

    @Test
    void queryWithAParameterAndTheTypesOfTheColumns() {
        FlowRun r = run(config("select * from pedidos where id = :id", "{\"id\":\"{{msg.payload.id}}\"}", null));
        JsonNode msg = json(r.result());
        assertThat(msg.get("rowCount").asInt()).isEqualTo(1);
        assertThat(msg.get("truncated").asBoolean()).isFalse();
        JsonNode row = msg.get("payload").get(0);
        assertThat(row.get("status").asString()).isEqualTo("enviado");
        assertThat(row.get("total").isNumber()).isTrue();
        assertThat(row.get("total").decimalValue()).isEqualByComparingTo("1234567890.12");
        assertThat(row.get("criado").asString()).isEqualTo("2026-03-01T10:15:30Z");
        assertThat(row.get("extra")).isEqualTo(json("{\"gift\":true}"));
        assertThat(row.get("tags")).isEqualTo(json("[\"a\",\"b\"]"));
        assertThat(row.get("qtds")).isEqualTo(json("[1,2]"));
        assertThat(row.get("dia").asString()).isEqualTo("2026-03-01");
        assertThat(row.get("foto").asString()).isEqualTo("AQI=");
    }

    @Test
    void injectionThroughTheParameterReturnsNothing() {
        FlowRun r = run(config("select status from pedidos where id = :id", "{\"id\":\"{{msg.payload.id}}\"}", null), "{\"id\":\"1' or '1'='1\"}");
        assertThat(json(r.result()).get("payload")).isEqualTo(json("[]"));
    }

    @Test
    void readOnlyByDefaultRefusesWrites() throws SQLException {
        FlowRun r = run(config("delete from pedidos", null, null));
        assertThat(r.steps().get(1).port()).isEqualTo("error");
        assertThat(json(r.result()).get("message").asString()).contains("read-only");
        assertThat(count()).isEqualTo(3);

        FlowRun write = run(config("insert into pedidos (id, status) values (:id, 'novo')", "{\"id\":\"9\"}", false));
        assertThat(json(write.result()).get("rowCount").asInt()).isEqualTo(1);
        assertThat(count()).isEqualTo(4);
    }

    @Test
    void slowQueryPassesTheStatementTimeout() {
        settings(Duration.ofMillis(300), 1000, ServerDatabase.none());
        FlowRun r = run(config("select pg_sleep(2)", null, null));
        assertThat(json(r.result()).get("message").asString()).contains("statement timeout").contains("AGENT_FLOWS_POSTGRES_STATEMENT_TIMEOUT");
    }

    @Test
    void rowsAreLimited() {
        settings(Duration.ofSeconds(5), 2, ServerDatabase.none());
        JsonNode msg = json(run(config("select id from pedidos order by id", null, null)).result());
        assertThat(msg.get("payload")).hasSize(2);
        assertThat(msg.get("truncated").asBoolean()).isTrue();
    }

    @Test
    void expressionsInTheSqlAndMissingParametersAreRefused() {
        FlowGraphValidator validator = new FlowGraphValidator(executor.registry(), expressions());
        FlowGraph withExpression = graph("t", List.of(node("pg", "postgres", config("select * from pedidos where id = '{{msg.payload.id}}'", null, null))), List.of());
        assertThatThrownBy(() -> validator.validate(withExpression)).isInstanceOf(ValidationException.class)
                .hasMessageContaining("Node 'pg' (postgres): sql cannot have expressions");
        FlowGraph missing = graph("t", List.of(node("pg", "postgres", config("select * from pedidos where id = :id and status = :status", "{\"id\":\"1\"}", null))), List.of());
        assertThatThrownBy(() -> validator.validate(missing)).hasMessageContaining("params has no 'status'");
    }

    @Test
    void connectionTestOkAndWrongPasswordWithoutShowingIt() {
        assertThat(connections.testPostgres(shop).ok()).isTrue();
        FlowConnection wrong = connections.create(request("wrong", SHOP, "not-the-password-42"));
        FlowConnectionViews.TestResult r = connections.testPostgres(wrong);
        assertThat(r.ok()).isFalse();
        assertThat(r.error()).contains("Authentication failed").doesNotContain("not-the-password-42");
    }

    @Test
    void theServerDatabaseIsRefusedOnSaveAndOnRun() {
        settings(Duration.ofSeconds(5), 1000, ServerDatabase.of("postgres", PostgresTestDatabase.url()));
        assertThatThrownBy(() -> connections.create(request("server", container.getDatabaseName(), container.getPassword())))
                .isInstanceOf(ValidationException.class).hasMessageContaining("own database");
        // Saved before the server moved to this database: refused when it runs
        FlowConnection saved = new FlowConnection("fconn_server", "server", FlowConnection.Type.POSTGRES, null,
                new FlowConnection.Postgres("localhost", container.getMappedPort(5432), container.getDatabaseName(), container.getUsername(),
                        FlowConnection.SslMode.DISABLE), shop.encryptedSecret(), 1, 1);
        store.save(saved);
        FlowRun r = run("{\"connection\":\"fconn_server\",\"sql\":\"select 1\"}");
        assertThat(json(r.result()).get("message").asString()).contains("own database");
    }

    @Test
    void behindATransactionPoolerNoStatementIsPreparedOnTheServer() {
        connections.update(shop.id(), new FlowConnectionViews.Request(null, null, null,
                new FlowConnectionViews.PostgresRequest(null, null, null, null, null, null, null, true)));
        for (int i = 0; i < 10; i++) {
            FlowRun r = run(config("select status from pedidos where id = :id", "{\"id\":\"{{msg.payload.id}}\"}", null));
            assertThat(json(r.result()).get("payload").get(0).get("status").asString()).isEqualTo("enviado");
        }
        // A pooler in transaction mode would send a named statement to another backend; with none, nothing breaks there
        FlowRun prepared = run(config("select count(*)::int as n from pg_prepared_statements", null, null));
        assertThat(json(prepared.result()).get("payload").get(0).get("n").asInt()).isZero();
    }

    @Test
    void theJdbcUrlTurnsOffServerPreparedStatementsOnlyBehindAPooler() {
        FlowConnection.Postgres direct = new FlowConnection.Postgres("db.shop.test", 5432, "shop", "reader", FlowConnection.SslMode.REQUIRE);
        FlowConnection.Postgres pooled = new FlowConnection.Postgres("aws-0-sa-east-1.pooler.supabase.com", 6543, "postgres",
                "postgres.abcd", FlowConnection.SslMode.REQUIRE, FlowConnection.Provider.SUPABASE, true);

        assertThat(PostgresPools.jdbcUrl(direct)).doesNotContain("prepareThreshold");
        assertThat(PostgresPools.jdbcUrl(pooled)).startsWith("jdbc:postgresql://aws-0-sa-east-1.pooler.supabase.com:6543/postgres?")
                .contains("sslmode=require").endsWith("&prepareThreshold=0");
    }

    @Test
    void theViewerHasItsOwnPoolAndEditingClosesBoth() throws SQLException {
        run(config("select 1 as one", null, null));
        var viewer = pools.viewerPool(shop, container.getPassword());

        assertThat(viewer).isNotSameAs(pools.pool(shop, container.getPassword()));
        assertThat(viewer.getMaximumPoolSize()).isEqualTo(1);
        try (Connection c = viewer.getConnection(); Statement s = c.createStatement(); var rs = s.executeQuery("select 1")) {
            assertThat(rs.next()).isTrue();
        }
        assertThat(pools.viewerPool(shop, container.getPassword())).isSameAs(viewer);

        connections.update(shop.id(), new FlowConnectionViews.Request("shop", null, null, null));
        assertThat(pools.cached(shop.id())).isFalse();
        assertThat(pools.viewerCached(shop.id())).isFalse();
        assertThat(viewer.isClosed()).isTrue();
    }

    @Test
    void editingTheConnectionClosesItsPool() {
        run(config("select 1 as one", null, null));
        assertThat(pools.cached(shop.id())).isTrue();
        connections.update(shop.id(), new FlowConnectionViews.Request("shop", null, null, null));
        assertThat(pools.cached(shop.id())).isFalse();
        assertThat(json(run(config("select 1 as one", null, null)).result()).get("payload").get(0).get("one").asInt()).isEqualTo(1);
    }
}
