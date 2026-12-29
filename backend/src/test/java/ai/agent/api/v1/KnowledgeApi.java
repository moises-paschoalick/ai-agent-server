package ai.agent.api.v1;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditQuery;
import ai.agent.persistence.PostgresDatabase;
import ai.agent.support.PostgresTestDatabase;
import ai.agent.support.StubChatModel;
import ai.agent.support.StubEmbeddingModel;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** The whole server on PostgreSQL with fake embeddings (stub:embed), and the calls the knowledge tests share. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"agent.store.type=postgres",
        "agent.embedding.model=stub:embed", "agent.llm.max-retries=0", "agent.llm.providers.anthropic.api-key=test-key",
        "agent.llm.providers.anthropic.discover=false", "agent.knowledge.max-chunks=40"})
@AutoConfigureMockMvc
@DirtiesContext
@Testcontainers(disabledWithoutDocker = true)
abstract class KnowledgeApi {

    static final String ID = "^%s[A-Za-z0-9]{24}$";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("agent.store.database-url", PostgresTestDatabase::url);
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    StubChatModel model;
    @Autowired
    AuditLog audit;
    @Autowired
    PostgresDatabase database;

    @BeforeEach
    void clean() {
        StubEmbeddingModel.failing(false);
        PostgresTestDatabase.truncate(database);
        model.reset();
    }

    ResultActions send(HttpMethod method, String path, String json) throws Exception {
        var request = request(method, path);
        return mvc.perform(json == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    ResultActions get(String path) throws Exception {
        return send(HttpMethod.GET, path, null);
    }

    ResultActions post(String path, String json) throws Exception {
        return send(HttpMethod.POST, path, json);
    }

    ResultActions patch(String path, String json) throws Exception {
        return send(HttpMethod.PATCH, path, json);
    }

    ResultActions delete(String path) throws Exception {
        return send(HttpMethod.DELETE, path, null);
    }

    ResultActions upload(String path, String name, byte[] bytes, String purpose) throws Exception {
        var request = multipart(path).file(new MockMultipartFile("file", name, null, bytes));
        return mvc.perform(purpose == null ? request : request.param("purpose", purpose));
    }

    static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    static <T> T read(ResultActions result, String path) throws Exception {
        return JsonPath.read(body(result), path);
    }

    static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    String base(String name) throws Exception {
        return read(post("/knowledge-bases", "{\"name\":\"" + name + "\"}"), "$.id");
    }

    /** A text already indexed; returns the id of the document. */
    String indexed(String baseId, String name, String text) throws Exception {
        String id = read(upload("/knowledge-bases/" + baseId + "/documents", name, utf8(text), null), "$.id");
        settled(baseId);
        return id;
    }

    void settled(String baseId) {
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(20))
                .until(() -> (int) read(get("/knowledge-bases/" + baseId), "$.documents.in_progress") == 0);
    }

    String file(String name, byte[] bytes) throws Exception {
        return read(upload("/v1/files", name, bytes, "assistants"), "$.id");
    }

    ResultActions createAssistant(String name, String tools, String... baseIds) throws Exception {
        return post("/v1/assistants", "{\"model\":\"stub:stub-model\",\"name\":\"" + name + "\",\"tools\":[" + tools
                + "],\"tool_resources\":{\"file_search\":{\"vector_store_ids\":" + ids(baseIds) + "}}}");
    }

    String assistant(String name, String... baseIds) throws Exception {
        return read(createAssistant(name, "{\"type\":\"file_search\"}", baseIds), "$.id");
    }

    static String ids(String... ids) {
        return ids.length == 0 ? "[]" : "[\"" + String.join("\",\"", ids) + "\"]";
    }

    List<AuditEvent> events() {
        return audit.query(new AuditQuery(null, null, null, null, null, AuditQuery.MAX_LIMIT));
    }
}
