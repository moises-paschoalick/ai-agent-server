package ai.agent.flows;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditQuery;
import ai.agent.audit.CostQuery;
import ai.agent.audit.CostReport;
import ai.agent.errors.NotFoundException;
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
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static ai.agent.flows.TestFlows.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The table viewer against a real database, as a user that only reads some tables. */
@Testcontainers(disabledWithoutDocker = true)
class TableViewerServiceTest {

    private static final String DB = "viewer_shop";
    private static final String READER = "viewer_reader";
    private static final String READER_PASSWORD = "reader-pw-7781";
    private static final String CPF = "123.456.789-00";

    @TempDir
    Path dir;

    private PostgreSQLContainer container;
    private PostgresPools pools;
    private FlowConnectionService connections;
    private InMemoryFlowConnectionStore store;
    private TableViewerService viewer;
    private FlowExecutor executor;
    private FlowConnection shop;
    private final List<AuditEvent> events = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() throws SQLException {
        container = PostgresTestDatabase.container();
        try (Connection c = admin(container.getDatabaseName()); Statement s = c.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS " + DB + " WITH (FORCE)");
            s.execute("CREATE DATABASE " + DB);
            s.execute("DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '" + READER + "') THEN "
                    + "CREATE ROLE " + READER + " LOGIN PASSWORD '" + READER_PASSWORD + "'; END IF; "
                    + "IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'viewer_other') THEN CREATE ROLE viewer_other; END IF; END $$");
            s.execute("GRANT viewer_other TO " + READER);
        }
        try (Connection c = admin(DB); Statement s = c.createStatement()) {
            s.execute("""
                    CREATE TABLE clientes (id int PRIMARY KEY, nome text NOT NULL);
                    CREATE TABLE pedidos (id int PRIMARY KEY, cliente_id int REFERENCES clientes (id), status text DEFAULT 'novo',
                                          criado_em timestamptz, dados jsonb, cpf text, codigo text UNIQUE);
                    INSERT INTO clientes VALUES (1, 'Ana'), (2, 'Bruno');
                    INSERT INTO pedidos SELECT g, 1 + g % 2, CASE WHEN g % 3 = 0 THEN 'pago' ELSE 'novo' END,
                                               '2026-01-01T00:00:00Z'::timestamptz + g * interval '1 hour',
                                               jsonb_build_object('n', g), CASE WHEN g = 7 THEN 'CPF_HERE' END, 'P' || g
                                        FROM generate_series(1, 120) g;
                    INSERT INTO pedidos (id, status, cpf) VALUES (500, 'x'' OR ''1''=''1', '50% off');
                    CREATE VIEW pedidos_abertos AS SELECT * FROM pedidos WHERE status = 'novo';
                    CREATE MATERIALIZED VIEW resumo AS SELECT status, count(*) AS n FROM pedidos GROUP BY status;
                    CREATE TABLE "Pedidos" (id int PRIMARY KEY, "Nome" text);
                    INSERT INTO "Pedidos" VALUES (1, 'maiúscula');
                    CREATE TABLE segredo (id int);
                    CREATE TABLE textos (id int PRIMARY KEY, corpo text);
                    INSERT INTO textos VALUES (1, repeat('a', 50000));
                    CREATE VIEW lenta AS SELECT pg_sleep(5)::text AS s;
                    CREATE SCHEMA outro;
                    CREATE TABLE outro.pedidos (id int, status text);
                    INSERT INTO outro.pedidos VALUES (1, 'do outro schema');
                    ANALYZE;
                    """.replace("CPF_HERE", CPF));
            s.execute("GRANT USAGE ON SCHEMA outro TO " + READER);
            s.execute("GRANT SELECT ON clientes, pedidos, pedidos_abertos, resumo, \"Pedidos\", textos, lenta, outro.pedidos TO " + READER);
        }
        FlowSettings d = FlowSettings.defaults();
        FlowSettings settings = new FlowSettings(true, Set.of(), d.env(), d.executionRetention(), 20, Duration.ofSeconds(30), 200,
                d.maxMsgBytes(), d.httpMaxBytes(), d.httpTimeout(), Duration.ofSeconds(2), 1000, d.memoryExecutions());
        pools = new PostgresPools();
        store = new InMemoryFlowConnectionStore(dir.toString(), Clock.systemUTC());
        connections = new FlowConnectionService(store, new InMemoryFlowStore(dir.toString(), Clock.systemUTC()),
                new SecretCipher(Base64.getEncoder().encodeToString(new byte[32])), new FlowHttpClient(settings), settings, Clock.systemUTC(),
                ServerDatabase.none(), pools);
        viewer = new TableViewerService(connections, pools, settings, capturing());
        executor = new FlowExecutor(registry(new PostgresNode(connections, pools, settings)), settings, expressions(), Clock.systemUTC());
        shop = connections.create(request("shop", READER, READER_PASSWORD));
    }

    @AfterEach
    void tearDown() {
        pools.close();
    }

    private AuditLog capturing() {
        AuditLog none = AuditLog.discarding();
        return new AuditLog() {
            @Override
            public void record(AuditEvent event) {
                events.add(event);
            }

            @Override
            public List<AuditEvent> query(AuditQuery query) {
                return none.query(query);
            }

            @Override
            public CostReport costs(CostQuery query) {
                return none.costs(query);
            }

            @Override
            public int deleteOlderThan(Instant cutoff) {
                return 0;
            }
        };
    }

    private Connection admin(String database) throws SQLException {
        return DriverManager.getConnection("jdbc:postgresql://" + container.getHost() + ":" + container.getMappedPort(5432) + "/" + database,
                container.getUsername(), container.getPassword());
    }

    private FlowConnectionViews.Request request(String name, String user, String password) {
        return new FlowConnectionViews.Request(name, "postgres", null, new FlowConnectionViews.PostgresRequest(container.getHost(),
                container.getMappedPort(5432), DB, user, password, "disable", null, null));
    }

    private static TableViewerViews.Filter filter(String column, String op, String value) {
        return new TableViewerViews.Filter(column, op, value == null ? null : JSON.getNodeFactory().stringNode(value));
    }

    private TableViewerViews.Rows rows(String table, Integer limit, Integer offset, String orderBy, String direction,
                                       TableViewerViews.Filter... filters) {
        return viewer.rows(shop.id(), "public", table, new TableViewerViews.RowsRequest(limit, offset, orderBy, direction, List.of(filters)));
    }

    private static List<String> names(List<JsonNode> nodes) {
        return nodes.stream().map(n -> n.get("name").asString()).toList();
    }

    // --- catalog

    @Test
    void schemasLeaveTheSystemOnesOut() {
        List<String> schemas = names(viewer.schemas(shop.id()));

        assertThat(schemas).contains("public", "outro").doesNotContain("pg_catalog", "information_schema", "pg_toast");
    }

    @Test
    void tablesComeWithKindAndEstimateAndOnlyWhatTheUserReads() {
        List<JsonNode> tables = viewer.tables(shop.id(), "public");

        assertThat(names(tables)).contains("pedidos", "pedidos_abertos", "resumo", "Pedidos").doesNotContain("segredo");
        JsonNode pedidos = tables.stream().filter(t -> t.get("name").asString().equals("pedidos")).findFirst().orElseThrow();
        assertThat(pedidos.get("kind").asString()).isEqualTo("table");
        assertThat(pedidos.get("estimated_rows").asLong()).isEqualTo(121);
        assertThat(tables).anySatisfy(t -> {
            assertThat(t.get("name").asString()).isEqualTo("pedidos_abertos");
            assertThat(t.get("kind").asString()).isEqualTo("view");
            assertThat(t.get("estimated_rows").isNull()).isTrue();
        });
        assertThat(tables).anyMatch(t -> t.get("name").asString().equals("resumo") && t.get("kind").asString().equals("materialized_view"));
        assertThatThrownBy(() -> viewer.tables(shop.id(), "nao_existe")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void structureHasColumnsKeysAndIndexes() {
        TableViewerViews.Structure s = viewer.structure(shop.id(), "public", "pedidos");

        assertThat(s.kind()).isEqualTo("table");
        assertThat(s.columns().get(0).get("name").asString()).isEqualTo("id");
        assertThat(s.columns().get(0).get("primary_key").asBoolean()).isTrue();
        assertThat(s.columns().get(0).get("nullable").asBoolean()).isFalse();
        assertThat(s.columns().get(0).has("pk_position")).isFalse();
        JsonNode status = s.columns().get(2);
        assertThat(status.get("type").asString()).isEqualTo("text");
        assertThat(status.get("default").asString()).isEqualTo("'novo'::text");
        assertThat(status.get("primary_key").asBoolean()).isFalse();
        JsonNode fk = s.foreignKeys().get(0);
        assertThat(fk.get("columns").get(0).asString()).isEqualTo("cliente_id");
        assertThat(fk.get("ref_table").asString()).isEqualTo("clientes");
        assertThat(fk.get("ref_columns").get(0).asString()).isEqualTo("id");
        assertThat(s.indexes()).anySatisfy(i -> {
            assertThat(i.get("columns").get(0).asString()).isEqualTo("codigo");
            assertThat(i.get("unique").asBoolean()).isTrue();
            assertThat(i.get("primary").asBoolean()).isFalse();
        });
        assertThat(viewer.structure(shop.id(), "public", "Pedidos").columns().get(1).get("name").asString()).isEqualTo("Nome");
        assertThatThrownBy(() -> viewer.structure(shop.id(), "public", "segredo")).isInstanceOf(NotFoundException.class);
    }

    // --- rows, filters and count

    @Test
    void secondPageInPrimaryKeyOrder() {
        TableViewerViews.Rows page = rows("pedidos", 50, 50, null, null);

        assertThat(page.rows().size()).isEqualTo(50);
        assertThat(page.rows().get(0).get("id").asInt()).isEqualTo(51);
        assertThat(page.rows().get(49).get("id").asInt()).isEqualTo(100);
        assertThat(page.hasMore()).isTrue();
        assertThat(page.columns()).startsWith("id", "cliente_id", "status");
        assertThat(page.rows().get(0).get("dados").get("n").asInt()).isEqualTo(51);
        assertThat(rows("pedidos", 50, 100, null, null).hasMore()).isFalse();
    }

    @Test
    void limitAndDirectionAreChecked() {
        assertThatThrownBy(() -> rows("pedidos", 500, 0, null, null)).isInstanceOf(ValidationException.class).hasMessageContaining("200");
        assertThatThrownBy(() -> rows("pedidos", 10, -1, null, null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> rows("pedidos", 10, 0, "id", "sideways")).isInstanceOf(ValidationException.class);
    }

    @Test
    void orderByAColumnFromTheCatalogOnly() throws SQLException {
        assertThat(rows("pedidos", 3, 0, "criado_em", "asc").rows().get(0).get("id").asInt()).isEqualTo(1);
        assertThat(rows("pedidos", 3, 0, "criado_em", "desc").rows().get(1).get("id").asInt()).isEqualTo(120); // nulls first

        assertThatThrownBy(() -> rows("pedidos", 10, 0, "id; DROP TABLE pedidos", null))
                .isInstanceOf(NotFoundException.class).hasMessageContaining("id; DROP TABLE pedidos");
        try (Connection c = admin(DB); Statement s = c.createStatement(); var rs = s.executeQuery("select count(*) from pedidos")) {
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(121);
        }
    }

    @Test
    void aTableWithCapitalsIsQuoted() {
        TableViewerViews.Rows r = viewer.rows(shop.id(), "public", "Pedidos", null);

        assertThat(r.rows().get(0).get("Nome").asString()).isEqualTo("maiúscula");
    }

    @Test
    void filtersGoAsParametersTypedByTheColumn() {
        assertThat(rows("pedidos", 200, 0, null, null, filter("status", "eq", "pago")).rows())
                .hasSize(40).allMatch(r -> r.get("status").asString().equals("pago"));
        assertThat(rows("pedidos", 200, 0, null, null, filter("id", "gte", "118")).rows()).hasSize(4);
        assertThat(rows("pedidos", 200, 0, null, null, filter("id", "lt", "3"), filter("status", "neq", "pago")).rows()).hasSize(2);
        assertThat(rows("pedidos", 200, 0, null, null, filter("cpf", "is_null", null)).rows()).hasSize(119);
        assertThat(rows("pedidos", 200, 0, null, null, filter("cpf", "not_null", null)).rows()).hasSize(2);
        assertThat(rows("pedidos", 200, 0, null, null, filter("criado_em", "lt", "2026-01-01T03:00:00Z")).rows()).hasSize(2);
    }

    @Test
    void aQuoteInTheValueIsJustText() {
        TableViewerViews.Rows r = rows("pedidos", 200, 0, null, null, filter("status", "eq", "x' OR '1'='1"));

        assertThat(r.rows()).hasSize(1);
        assertThat(r.rows().get(0).get("id").asInt()).isEqualTo(500);
    }

    @Test
    void containsIgnoresCaseAndTakesWildcardsLiterally() {
        assertThat(rows("pedidos", 200, 0, null, null, filter("cpf", "contains", "50%")).rows()).hasSize(1);
        assertThat(rows("pedidos", 200, 0, null, null, filter("cpf", "contains", "5_%")).rows()).isEmpty();
        assertThat(rows("pedidos", 200, 0, null, null, filter("status", "contains", "PAG")).rows()).hasSize(40);
        assertThat(rows("pedidos", 200, 0, null, null, filter("dados", "contains", "\"n\": 7}")).rows()).hasSize(1);
    }

    @Test
    void aValueTheColumnCannotTakeComesBackWithTheDatabaseMessage() {
        assertThatThrownBy(() -> rows("pedidos", 10, 0, null, null, filter("id", "eq", "abc")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("abc").hasMessageNotContaining(READER_PASSWORD);
        assertThatThrownBy(() -> rows("pedidos", 10, 0, null, null, filter("id", "like", "1")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Filter op");
        assertThatThrownBy(() -> rows("pedidos", 10, 0, null, null, filter("id", "eq", null)))
                .isInstanceOf(ValidationException.class).hasMessageContaining("needs a value");
        assertThatThrownBy(() -> rows("pedidos", 10, 0, null, null, filter("nao_existe", "eq", "1")))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void exactCountWithTheFilters() {
        TableViewerViews.Count c = viewer.count(shop.id(), "public", "pedidos",
                new TableViewerViews.CountRequest(List.of(filter("status", "eq", "pago"))));

        assertThat(c.count()).isEqualTo(40);
        assertThat(viewer.count(shop.id(), "public", "pedidos", null).count()).isEqualTo(121);
    }

    @Test
    void aSlowCountStopsAtTheTimeout() {
        assertThatThrownBy(() -> viewer.count(shop.id(), "public", "lenta", null))
                .isInstanceOf(ValidationException.class).hasMessageContaining("statement timeout");
    }

    @Test
    void longCellsAreCutAndNamed() {
        TableViewerViews.Rows r = viewer.rows(shop.id(), "public", "textos", null);

        assertThat(r.rows().get(0).get("corpo").asString()).hasSize(10_000);
        assertThat(r.truncatedCells()).containsExactly(new TableViewerViews.Cell(0, "corpo"));
    }

    // --- editor

    private TableViewerViews.QueryResult query(String sql) {
        return viewer.query(shop.id(), new TableViewerViews.QueryRequest(sql));
    }

    @Test
    void theNodesSqlRunsWithItsParametersAsParameters() {
        TableViewerViews.QueryResult r = viewer.query(shop.id(), new TableViewerViews.QueryRequest(
                "select id, status, id::text as label from pedidos where status = :status and id < :max order by id", Map.of("status", "pago", "max", "10")));
        assertThat(r.rows()).isNotEmpty().allSatisfy(row -> assertThat(row.get("status").asString()).isEqualTo("pago"));
        assertThat(r.rows()).allSatisfy(row -> assertThat(row.get("id").asInt()).isLessThan(10));

        // The value is a parameter: a quote in it is data, not SQL
        TableViewerViews.QueryResult injected = viewer.query(shop.id(), new TableViewerViews.QueryRequest(
                "select id from pedidos where status = :status", Map.of("status", "x' OR '1'='1")));
        assertThat(injected.rows()).extracting(row -> row.get("id").asInt()).containsExactly(500);
    }

    @Test
    void aMissingParameterIsRefusedBeforeTheDatabase() {
        assertThatThrownBy(() -> viewer.query(shop.id(), new TableViewerViews.QueryRequest(
                "select * from pedidos where id = :id and status = :status", Map.of("id", "1"))))
                .isInstanceOf(ValidationException.class).hasMessageContaining(":status");
    }

    @Test
    void aSelectWithAJoin() {
        TableViewerViews.QueryResult r = query("select p.id, c.nome, c.id from pedidos p join clientes c on c.id = p.cliente_id order by p.id limit 3");

        assertThat(r.columns()).containsExactly("id", "nome", "id_2");
        assertThat(r.rows()).hasSize(3);
        assertThat(r.rows().get(0).get("nome").asString()).isEqualTo("Bruno");
        assertThat(r.truncated()).isFalse();
    }

    @Test
    void theResultIsCutAtTheRowLimit() {
        TableViewerViews.QueryResult r = query("select g from generate_series(1, 5000) g");

        assertThat(r.rows()).hasSize(1000);
        assertThat(r.truncated()).isTrue();
    }

    @Test
    void aJsonbQuestionMarkIsAnOperatorNotAParameter() {
        assertThat(query("select count(*)::int as n from pedidos where dados ? 'n'").rows().get(0).get("n").asInt()).isEqualTo(120);
    }

    @Test
    void writesAreRefusedEvenHiddenInACte() throws SQLException {
        assertThatThrownBy(() -> query("DELETE FROM pedidos")).isInstanceOf(ValidationException.class).hasMessageContaining("read statements");
        assertThatThrownBy(() -> query("SELECT 1; SELECT 2")).isInstanceOf(ValidationException.class).hasMessageContaining("one statement");
        assertThatThrownBy(() -> query("WITH x AS (DELETE FROM pedidos RETURNING *) SELECT * FROM x"))
                .isInstanceOf(ValidationException.class).hasMessageContaining("read-only");
        try (Connection c = admin(DB); Statement s = c.createStatement(); var rs = s.executeQuery("select count(*) from pedidos")) {
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(121);
        }
    }

    @Test
    void aSlowQueryStopsAtTheTimeout() {
        long start = System.nanoTime();
        assertThatThrownBy(() -> query("SELECT pg_sleep(30)")).isInstanceOf(ValidationException.class).hasMessageContaining("statement timeout");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
        // The connection still works after the cancel
        assertThat(query("select 1 as one").rows().get(0).get("one").asInt()).isEqualTo(1);
    }

    @Test
    void whatTheEditorSetsInTheSessionDoesNotStay() {
        query("SELECT set_config('search_path', 'outro', false)");
        assertThat(query("SELECT status FROM pedidos ORDER BY id LIMIT 1").rows().get(0).get("status").asString()).isNotEqualTo("do outro schema");

        query("SELECT set_config('role', 'viewer_other', false)");
        assertThat(query("SELECT current_user AS u").rows().get(0).get("u").asString()).isEqualTo(READER);

        query("SELECT set_config('default_transaction_read_only', 'off', false)");
        assertThat(query("SHOW default_transaction_read_only").rows().get(0).get("default_transaction_read_only").asString()).isEqualTo("on");
    }

    @Test
    void theNodesNeverSeeTheEditorsSession() {
        query("SELECT set_config('search_path', 'outro', false)");

        FlowGraph g = graph("get_order", List.of(node("pg", "postgres", "{\"connection\":\"" + shop.id() + "\",\"sql\":\"select status from pedidos where id = 1\"}"),
                node("out", "tool-output", "{}")), List.of(edge("trigger", "0", "pg"), edge("pg", "0", "out")));
        FlowRun r = executor.execute(g, json("{\"id\":\"1\"}"), () -> false, s -> s);

        assertThat(json(r.result()).isArray()).as(r.result()).isTrue();
        assertThat(json(r.result()).get(0).get("status").asString()).isEqualTo("novo");
    }

    // --- connections, errors and audit

    @Test
    void anHttpConnectionHasNoTables() {
        FlowConnection http = connections.create(new FlowConnectionViews.Request("api", "http",
                new FlowConnectionViews.HttpRequest("https://api.shop.test", null, null), null));

        assertThatThrownBy(() -> viewer.schemas(http.id())).isInstanceOf(ValidationException.class).hasMessageContaining("Only Postgres");
        assertThatThrownBy(() -> viewer.schemas("fconn_nope")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void theServerDatabaseIsRefused() {
        FlowConnectionService guarded = new FlowConnectionService(store, new InMemoryFlowStore(dir.toString(), Clock.systemUTC()),
                new SecretCipher(Base64.getEncoder().encodeToString(new byte[32])), new FlowHttpClient(FlowSettings.defaults()),
                FlowSettings.defaults(), Clock.systemUTC(),
                ServerDatabase.of("postgres", "jdbc:postgresql://" + container.getHost() + ":" + container.getMappedPort(5432) + "/" + DB),
                pools);
        TableViewerService guardedViewer = new TableViewerService(guarded, pools, FlowSettings.defaults(), capturing());

        assertThatThrownBy(() -> guardedViewer.schemas(shop.id())).isInstanceOf(ValidationException.class).hasMessageContaining("own database");
    }

    @Test
    void aWrongPasswordSaysSoWithoutShowingIt() {
        FlowConnection wrong = connections.create(request("wrong", READER, "not-the-password-42"));

        assertThatThrownBy(() -> viewer.schemas(wrong.id())).isInstanceOf(ValidationException.class)
                .hasMessageContaining("Authentication failed").hasMessageNotContaining("not-the-password-42");
    }

    @Test
    void eachDataReadIsAuditedWithoutTheData() {
        viewer.schemas(shop.id());
        viewer.structure(shop.id(), "public", "pedidos");
        assertThat(events).isEmpty();

        rows("pedidos", 50, 0, null, null, filter("cpf", "eq", CPF));
        rows("pedidos", 50, 0, null, null);
        query("SELECT * FROM pedidos WHERE cpf = '" + CPF + "'");
        assertThatThrownBy(() -> query("SELECT pg_sleep(30)")).isInstanceOf(ValidationException.class);

        assertThat(events).hasSize(4).allMatch(e -> e.type().equals(AuditEvent.DB_QUERY)).noneMatch(e -> e.toString().contains(CPF));
        AuditEvent page = events.get(1);
        assertThat(page.detail()).containsEntry("connection_id", shop.id()).containsEntry("kind", "rows")
                .containsEntry("schema", "public").containsEntry("table", "pedidos").containsEntry("rows", 50L);
        assertThat(page.outcome()).isEqualTo("success");
        assertThat(page.latencyMs()).isNotNull();
        assertThat(events.get(3).detail()).containsEntry("kind", "query");
        assertThat(events.get(3).outcome()).isEqualTo("error");
    }
}
