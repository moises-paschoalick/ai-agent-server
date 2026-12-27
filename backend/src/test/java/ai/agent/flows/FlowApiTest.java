package ai.agent.flows;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditQuery;
import ai.agent.runs.RunStore;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /flows and /flow-connections over the whole application, with a local HTTP API allowed by AGENT_FLOWS_ALLOWED_HOSTS. */
@SpringBootTest(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.flows.allowed-hosts=localhost"})
@AutoConfigureMockMvc
class FlowApiTest {

    private static final String TOKEN = "tok-api-secret-987";
    private static HttpServer api;

    @TempDir
    static Path dataDir;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("agent.data-dir", dataDir::toString);
    }

    @BeforeAll
    static void startApi() throws Exception {
        api = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        api.createContext("/orders/", ex -> {
            boolean found = ex.getRequestURI().getPath().endsWith("/A1");
            byte[] body = (found ? "{\"id\":\"A1\",\"status\":\"sent\"}" : "{\"error\":\"not found\"}").getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(found ? 200 : 404, body.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(body);
            }
        });
        api.start();
    }

    @AfterAll
    static void stopApi() {
        api.stop(0);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private AuditLog audit;
    @Autowired
    private RunStore runs;

    private static String base() {
        return "http://localhost:" + api.getAddress().getPort();
    }

    private static final String TRIGGER = "\"trigger\":{\"name\":\"%s\",\"description\":\"Looks up an order\",\"parameters\":"
            + "{\"type\":\"object\",\"properties\":{\"id\":{\"type\":\"string\"}},\"required\":[\"id\"]}}";

    /** Tool → HTTP → Switch (200..299 | else) → Set → Tool output. */
    private static String orderFlow(String tool, String url) {
        return "{\"name\":\"Order lookup\"," + TRIGGER.formatted(tool) + ","
                + "\"nodes\":["
                + "{\"id\":\"http\",\"type\":\"http-request\",\"config\":{\"url\":\"" + url + "\"},\"error_port\":true,\"position\":{\"x\":200,\"y\":0}},"
                + "{\"id\":\"sw\",\"type\":\"switch\",\"config\":{\"property\":\"msg.statusCode\",\"rules\":[{\"op\":\"between\",\"value\":200,\"value2\":299},{\"op\":\"else\"}]}},"
                + "{\"id\":\"missing\",\"type\":\"set\",\"config\":{\"operations\":[{\"op\":\"set\",\"path\":\"msg.payload\",\"value\":{\"found\":false}}]}},"
                + "{\"id\":\"out\",\"type\":\"tool-output\",\"config\":{}},"
                + "{\"id\":\"err\",\"type\":\"tool-output\",\"config\":{\"path\":\"msg.error\"}}],"
                + "\"edges\":[{\"source\":\"trigger\",\"source_port\":\"0\",\"target\":\"http\"},"
                + "{\"source\":\"http\",\"source_port\":\"0\",\"target\":\"sw\"},"
                + "{\"source\":\"http\",\"source_port\":\"error\",\"target\":\"err\"},"
                + "{\"source\":\"sw\",\"source_port\":\"0\",\"target\":\"out\"},"
                + "{\"source\":\"sw\",\"source_port\":\"1\",\"target\":\"missing\"},"
                + "{\"source\":\"missing\",\"source_port\":\"0\",\"target\":\"out\"}]}";
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String create(String body) throws Exception {
        String json = call(post("/flows"), body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.id");
    }

    private List<AuditEvent> events(String type) {
        return audit.query(new AuditQuery(null, null, null, type, null, 500));
    }

    @Test
    void createAndRead() throws Exception {
        String id = create(orderFlow("lookup_a", base() + "/orders/{{msg.payload.id}}"));
        mvc.perform(get("/flows/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(startsWith("flow_")))
                .andExpect(jsonPath("$.object").value("flow"))
                .andExpect(jsonPath("$.status").value("draft"))
                .andExpect(jsonPath("$.published_version").value(nullValue()))
                .andExpect(jsonPath("$.trigger.name").value("lookup_a"))
                .andExpect(jsonPath("$.nodes[0].position.x").value(200))
                .andExpect(jsonPath("$.nodes[0].error_port").value(true))
                .andExpect(jsonPath("$.edges[2].source_port").value("error"));
        mvc.perform(get("/flows/flow_missing")).andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("not_found"));
        assertThat(events("flow_created")).anyMatch(e -> id.equals(e.detail().get("flow_id")));
    }

    @Test
    void invalidGraphNamesTheEdgeAndTheNode() throws Exception {
        String body = "{" + TRIGGER.formatted("bad_edge") + ",\"nodes\":[{\"id\":\"s\",\"type\":\"set\",\"config\":{\"operations\":[]}}],"
                + "\"edges\":[{\"source\":\"s\",\"source_port\":\"3\",\"target\":\"s\"}]}";
        call(post("/flows"), body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"))
                .andExpect(jsonPath("$.error.message").value(containsString("Edge 's':3 -> 's'")));
        String arrayRoot = "{\"trigger\":{\"name\":\"t\",\"parameters\":{\"type\":\"array\"}},\"nodes\":[],\"edges\":[]}";
        call(post("/flows"), arrayRoot).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Invalid tool schema at parameters: root type must be \"object\""));
    }

    @Test
    void publishEditAndUnpublish() throws Exception {
        String id = create(orderFlow("lookup_b", base() + "/orders/{{msg.payload.id}}"));
        mvc.perform(post("/flows/" + id + "/publish")).andExpect(status().isOk())
                .andExpect(jsonPath("$.published_version").value(1))
                .andExpect(jsonPath("$.status").value("published"))
                .andExpect(jsonPath("$.tool_name").value("lookup_b"))
                .andExpect(jsonPath("$.draft_changed").value(false));
        assertThat(events("flow_published")).anyMatch(e -> id.equals(e.detail().get("flow_id")) && Integer.valueOf(1).equals(e.detail().get("version")));

        call(put("/flows/" + id), orderFlow("lookup_b", base() + "/orders/v2/{{msg.payload.id}}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.published_version").value(1))
                .andExpect(jsonPath("$.draft_changed").value(true));
        mvc.perform(post("/flows/" + id + "/publish")).andExpect(jsonPath("$.published_version").value(2))
                .andExpect(jsonPath("$.versions.length()").value(2));

        mvc.perform(post("/flows/" + id + "/unpublish")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("draft"))
                .andExpect(jsonPath("$.published_version").value(nullValue()));
        assertThat(events("flow_unpublished")).anyMatch(e -> id.equals(e.detail().get("flow_id")));
    }

    @Test
    void publishNeedsAReachableOutputAndAFreeName() throws Exception {
        String noOutput = "{" + TRIGGER.formatted("lookup_c") + ",\"nodes\":[{\"id\":\"s\",\"type\":\"set\",\"config\":{\"operations\":[]}}],"
                + "\"edges\":[{\"source\":\"trigger\",\"source_port\":\"0\",\"target\":\"s\"}]}";
        String id = create(noOutput);
        mvc.perform(post("/flows/" + id + "/publish")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(containsString("Tool output")));
        mvc.perform(get("/flows/" + id)).andExpect(jsonPath("$.published_version").value(nullValue()));

        String calculate = create(orderFlow("calculate", base() + "/orders/x"));
        mvc.perform(post("/flows/" + calculate + "/publish")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("conflict"));

        // A second flow cannot even be created with a name another flow uses
        String first = create(orderFlow("lookup_twice", base() + "/orders/x"));
        call(post("/flows"), orderFlow("lookup_twice", base() + "/orders/y")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.message").value(containsString("already uses the tool name 'lookup_twice'")));
        mvc.perform(post("/flows/" + first + "/publish")).andExpect(status().isOk());
    }

    @Test
    void testTheDraftAndReadItsExecutions() throws Exception {
        String id = create(orderFlow("lookup_d", base() + "/orders/{{msg.payload.id}}"));
        var runsBefore = runs.all();
        String ok = call(post("/flows/" + id + "/test"), "{\"arguments\":{\"id\":\"A1\"}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.flow_version").value("draft"))
                .andExpect(jsonPath("$.result").value("{\"id\":\"A1\",\"status\":\"sent\"}"))
                .andReturn().getResponse().getContentAsString();
        assertThat(runs.all()).isEqualTo(runsBefore);

        // 404 from the API: Tool → HTTP → Switch (output 1) → Set → Tool output
        String missing = call(post("/flows/" + id + "/test"), "{\"arguments\":{\"id\":\"B2\"}}")
                .andExpect(jsonPath("$.result").value("{\"found\":false}"))
                .andReturn().getResponse().getContentAsString();
        String missingId = JsonPath.read(missing, "$.id");
        mvc.perform(get("/flows/" + id + "/executions/" + missingId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].node_id").value("trigger"))
                .andExpect(jsonPath("$.steps[1].node_id").value("http"))
                .andExpect(jsonPath("$.steps[1].output.statusCode").value(404))
                .andExpect(jsonPath("$.steps[2].node_id").value("sw"))
                .andExpect(jsonPath("$.steps[2].port").value("1"))
                .andExpect(jsonPath("$.steps[3].node_id").value("missing"))
                .andExpect(jsonPath("$.steps[4].node_id").value("out"));

        // The arguments of the last test stay saved
        mvc.perform(get("/flows/" + id)).andExpect(jsonPath("$.last_test_arguments.id").value("B2"));

        // A failing HTTP node without its error edge: the step shows the error and the result is {"error": ...}
        String blocked = orderFlow("lookup_d", "http://169.254.169.254/latest/meta-data").replace(
                ",{\"source\":\"http\",\"source_port\":\"error\",\"target\":\"err\"}", "").replace("\"error_port\":true", "\"error_port\":false");
        call(put("/flows/" + id), blocked).andExpect(status().isOk());
        call(post("/flows/" + id + "/test"), "{\"arguments\":{\"id\":\"A1\"}}")
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.result").value(containsString("{\"error\":")))
                .andExpect(jsonPath("$.steps[1].node_id").value("http"))
                .andExpect(jsonPath("$.steps[1].error").value(containsString("Blocked destination")));
        assertThat(runs.all()).isEqualTo(runsBefore);

        mvc.perform(get("/flows/" + id + "/executions")).andExpect(jsonPath("$.object").value("list"))
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].status").value("error"))
                .andExpect(jsonPath("$.data[0].steps").doesNotExist());
        mvc.perform(get("/flows/" + id + "/executions").param("status", "error")).andExpect(jsonPath("$.data.length()").value(1));
        assertThat(ok).contains("\"steps\"");
    }

    @Test
    void deletingAFlowDeletesItsExecutions() throws Exception {
        String id = create(orderFlow("lookup_e", base() + "/orders/{{msg.payload.id}}"));
        call(post("/flows/" + id + "/test"), "{\"arguments\":{\"id\":\"A1\"}}").andExpect(status().isOk());
        mvc.perform(delete("/flows/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(true));
        mvc.perform(get("/flows/" + id)).andExpect(status().isNotFound());
        mvc.perform(get("/flows/" + id + "/executions")).andExpect(status().isNotFound());
        assertThat(events("flow_deleted")).anyMatch(e -> id.equals(e.detail().get("flow_id")));
    }

    @Test
    void connectionsKeepTheSecretInside() throws Exception {
        String body = "{\"name\":\"shop-api\",\"type\":\"http\",\"http\":{\"base_url\":\"" + base() + "\",\"auth\":{\"type\":\"bearer\",\"secret\":\"" + TOKEN + "\"}}}";
        String created = call(post("/flow-connections"), body).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(startsWith("fconn_")))
                .andExpect(jsonPath("$.http.auth.type").value("bearer"))
                .andExpect(jsonPath("$.http.auth.secret_set").value(true))
                .andExpect(content().string(not(containsString(TOKEN))))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        assertThat(Files.readString(dataDir.resolve(InMemoryFlowConnectionStore.FILE_NAME))).doesNotContain(TOKEN);

        call(post("/flow-connections"), body).andExpect(status().isConflict());
        call(put("/flow-connections/" + id), "{\"http\":{\"auth\":{\"secret\":\"tok-another-secret-654\"}}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.http.auth.secret_set").value(true));
        assertThat(events("flow_connection_updated")).anyMatch(e -> id.equals(e.detail().get("connection_id")))
                .noneMatch(e -> e.toString().contains("tok-another-secret-654"));

        call(post("/flow-connections/" + id + "/test"), "{\"path\":\"/orders/A1\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.duration_ms").exists())
                .andExpect(content().string(not(containsString("sent"))));

        // Before saving: a new connection without a name, and the edit of this one keeping its saved secret; nothing is stored
        String stored = Files.readString(dataDir.resolve(InMemoryFlowConnectionStore.FILE_NAME));
        call(post("/flow-connections/test?path=/orders/A1"), "{\"type\":\"http\",\"http\":{\"base_url\":\"" + base()
                + "\",\"auth\":{\"type\":\"bearer\",\"secret\":\"" + TOKEN + "\"}}}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true)).andExpect(jsonPath("$.status").value(200));
        call(post("/flow-connections/test?id=" + id + "&path=/orders/A1"), "{\"name\":\"shop-api\",\"http\":{\"base_url\":\"" + base() + "\"}}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
        call(post("/flow-connections/test"), "{\"type\":\"http\",\"http\":{\"base_url\":\"ftp://x\"}}").andExpect(status().isBadRequest());
        assertThat(Files.readString(dataDir.resolve(InMemoryFlowConnectionStore.FILE_NAME))).isEqualTo(stored);

        String flow = "{" + TRIGGER.formatted("lookup_conn") + ",\"nodes\":[{\"id\":\"http\",\"type\":\"http-request\",\"config\":"
                + "{\"connection\":\"" + id + "\",\"path\":\"/orders/{{msg.payload.id}}\"}},{\"id\":\"out\",\"type\":\"tool-output\",\"config\":{}}],"
                + "\"edges\":[{\"source\":\"trigger\",\"target\":\"http\"},{\"source\":\"http\",\"target\":\"out\"}]}";
        String flowId = create(flow);
        call(post("/flows/" + flowId + "/test"), "{\"arguments\":{\"id\":\"A1\"}}").andExpect(jsonPath("$.result").value("{\"id\":\"A1\",\"status\":\"sent\"}"));
        mvc.perform(delete("/flow-connections/" + id)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.message").value(containsString(flowId)));
        mvc.perform(delete("/flows/" + flowId)).andExpect(status().isOk());
        mvc.perform(delete("/flow-connections/" + id)).andExpect(status().isOk());
        assertThat(events("flow_connection_deleted")).anyMatch(e -> id.equals(e.detail().get("connection_id")));
    }

    @Test
    void aPostgresConnectionKeepsProviderAndPooler() throws Exception {
        String body = "{\"name\":\"supabase-shop\",\"type\":\"postgres\",\"postgres\":{\"host\":\"aws-0-sa-east-1.pooler.supabase.com\","
                + "\"port\":6543,\"database\":\"postgres\",\"username\":\"postgres.abcd\",\"password\":\"pw-supabase-123\","
                + "\"provider\":\"supabase\",\"transaction_pooler\":true}}";
        String created = call(post("/flow-connections"), body).andExpect(status().isOk())
                .andExpect(jsonPath("$.postgres.provider").value("supabase"))
                .andExpect(jsonPath("$.postgres.transaction_pooler").value(true))
                .andExpect(jsonPath("$.postgres.ssl_mode").value("require"))
                .andExpect(content().string(not(containsString("pw-supabase-123"))))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        // Editing another field keeps both
        call(put("/flow-connections/" + id), "{\"postgres\":{\"port\":5432}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.postgres.provider").value("supabase"))
                .andExpect(jsonPath("$.postgres.transaction_pooler").value(true));
        call(put("/flow-connections/" + id), "{\"postgres\":{\"transaction_pooler\":false}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.postgres.transaction_pooler").value(false));

        String plain = "{\"name\":\"plain-db\",\"type\":\"postgres\",\"postgres\":{\"host\":\"db.shop.test\",\"database\":\"shop\","
                + "\"username\":\"reader\",\"password\":\"pw\"}}";
        String plainId = JsonPath.read(call(post("/flow-connections"), plain).andExpect(status().isOk())
                .andExpect(jsonPath("$.postgres.provider").value("postgres"))
                .andExpect(jsonPath("$.postgres.transaction_pooler").value(false))
                .andReturn().getResponse().getContentAsString(), "$.id");

        call(post("/flow-connections"), body.replace("supabase-shop", "other").replace("\"supabase\"", "\"neon\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(containsString("postgres.provider")));
        mvc.perform(delete("/flow-connections/" + id)).andExpect(status().isOk());
        mvc.perform(delete("/flow-connections/" + plainId)).andExpect(status().isOk());
    }

    @Test
    void theTableViewerRoutesAnswerForPostgresConnectionsOnly() throws Exception {
        mvc.perform(get("/flow-connections/fconn_nope/schemas")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("not_found"));
        String http = "{\"name\":\"viewer-http\",\"type\":\"http\",\"http\":{\"base_url\":\"" + base() + "\"}}";
        String id = JsonPath.read(call(post("/flow-connections"), http).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(get("/flow-connections/" + id + "/schemas")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"))
                .andExpect(jsonPath("$.error.message").value(containsString("Only Postgres")));
        call(post("/flow-connections/" + id + "/query"), "{\"sql\":\"SELECT 1; SELECT 2\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(containsString("one statement")));
        call(post("/flow-connections/" + id + "/schemas/public/tables/t/rows"), "{\"limit\":500}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(containsString("200")));
        mvc.perform(delete("/flow-connections/" + id)).andExpect(status().isOk());
    }

    @Test
    void catalogShowsPublishedFlowsAndKeepsThemOutOfItsEdits() throws Exception {
        String id = create(orderFlow("consultar_catalogo", base() + "/orders/{{msg.payload.id}}"));
        mvc.perform(get("/tools")).andExpect(jsonPath("$[?(@.name == 'consultar_catalogo')]").isEmpty());
        mvc.perform(post("/flows/" + id + "/publish")).andExpect(status().isOk());
        mvc.perform(post("/flows/" + id + "/publish")).andExpect(status().isOk());

        mvc.perform(get("/tools")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'consultar_catalogo')].kind").value("flow"))
                .andExpect(jsonPath("$[?(@.name == 'consultar_catalogo')].flow_id").value(id))
                .andExpect(jsonPath("$[?(@.name == 'consultar_catalogo')].flow_version").value(2))
                .andExpect(jsonPath("$[?(@.name == 'consultar_catalogo')].description").value("Looks up an order"))
                .andExpect(jsonPath("$[?(@.name == 'get_weather')].flow_id").isEmpty());
        mvc.perform(get("/tools/consultar_catalogo")).andExpect(jsonPath("$.kind").value("flow"));

        call(post("/tools"), "{\"name\":\"consultar_catalogo\",\"description\":\"x\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("conflict"));
        call(put("/tools/consultar_catalogo"), "{\"description\":\"x\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.message").value(containsString("/flows")));
        mvc.perform(delete("/tools/consultar_catalogo")).andExpect(status().isConflict());
        mvc.perform(get("/flows/" + id)).andExpect(jsonPath("$.status").value("published"));

        mvc.perform(post("/flows/" + id + "/unpublish")).andExpect(status().isOk());
        mvc.perform(get("/tools")).andExpect(jsonPath("$[?(@.name == 'consultar_catalogo')]").isEmpty());
    }
}
