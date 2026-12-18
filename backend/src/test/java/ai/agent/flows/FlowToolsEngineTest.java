package ai.agent.flows;

import ai.agent.assistants.AssistantTool;
import ai.agent.assistants.AssistantToolPolicy;
import ai.agent.audit.AuditLog;
import ai.agent.audit.AuditQuery;
import ai.agent.engine.AgentRunner;
import ai.agent.engine.FlowTools;
import ai.agent.engine.RunConfig;
import ai.agent.engine.RunContext;
import ai.agent.engine.RunOutcome;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
import ai.agent.services.ChatService;
import ai.agent.support.StubChatModel;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.agent.tool.ToolSpecification;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;

/** Flow tools through the agent engine: offered only when declared, run on the server, audited and cancellable. */
@SpringBootTest(properties = {"agent.secrets-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "agent.flows.allowed-hosts=localhost"})
class FlowToolsEngineTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final AtomicBoolean cancel = new AtomicBoolean();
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
        // The run is cancelled while the HTTP node waits for this answer
        api.createContext("/slow", ex -> {
            cancel.set(true);
            byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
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
    private FlowService flows;
    @Autowired
    private AgentRunner runner;
    @Autowired
    private AssistantToolPolicy policy;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private StubChatModel model;
    @Autowired
    private AuditLog audit;
    @Autowired
    private FlowTools flowTools;
    @Autowired
    private ChatService chat;

    private String threadId;

    private static final String TRIGGER = "\"trigger\":{\"name\":\"%s\",\"description\":\"Looks up an order\",\"parameters\":"
            + "{\"type\":\"object\",\"properties\":{\"id\":{\"type\":\"string\"}},\"required\":[\"id\"]}}";

    private Flow publish(String tool, String nodes, String edges) {
        String id = flows.published(tool).map(Flow::id).orElse(null);
        if (id != null) {
            return flows.get(id);
        }
        FlowViews.Request request = JSON.readValue("{" + TRIGGER.formatted(tool) + ",\"nodes\":" + nodes + ",\"edges\":" + edges + "}",
                FlowViews.Request.class);
        return flows.publish(flows.create(request).id());
    }

    private Flow lookup() {
        return publish("consultar_pedido",
                "[{\"id\":\"s\",\"type\":\"set\",\"config\":{\"operations\":[{\"op\":\"set\",\"path\":\"msg.payload.status\",\"value\":\"enviado\"}]}},"
                        + "{\"id\":\"out\",\"type\":\"tool-output\",\"config\":{}}]",
                "[{\"source\":\"trigger\",\"target\":\"s\"},{\"source\":\"s\",\"target\":\"out\"}]");
    }

    private static AssistantTool declared(String name) {
        return AssistantTool.function(name, "copy kept by the assistant", Map.of("type", "object", "properties", Map.of()), null);
    }

    private RunConfig config(String... declared) {
        AssistantToolPolicy.ExecutionTools tools = policy.resolve(java.util.Arrays.stream(declared).map(FlowToolsEngineTest::declared).toList());
        return new RunConfig(null, null, tools.clientTools(), null, tools.systemTools(), tools.internalTools(), tools.flowTools());
    }

    private List<StoredMessage> history() {
        return conversations.messages(threadId);
    }

    @BeforeEach
    void setUp() {
        model.reset();
        cancel.set(false);
        lookup();
        threadId = conversations.create();
        conversations.append(threadId, StoredMessage.user(threadId, "meu pedido A1?"));
    }

    @Test
    void declaredFlowIsOfferedWithThePublishedSchemaAndRunsOnTheServer() {
        model.enqueueToolCalls(call("call_1", "consultar_pedido", "{\"id\":\"A1\"}"));
        model.enqueueText("Seu pedido foi enviado.");

        RunOutcome outcome = runner.run(threadId, config("consultar_pedido"), new RunContext("run_flow_1", null, () -> false, 0));

        ToolSpecification offered = model.requests().getFirst().toolSpecifications().stream()
                .filter(t -> t.name().equals("consultar_pedido")).findFirst().orElseThrow();
        assertThat(offered.description()).isEqualTo("Looks up an order");
        assertThat(offered.parameters().required()).containsExactly("id");
        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.MessageOutcome.class, o -> assertThat(o.text()).isEqualTo("Seu pedido foi enviado."));
        assertThat(history()).extracting(StoredMessage::role).containsExactly(StoredMessage.Role.USER, StoredMessage.Role.ASSISTANT,
                StoredMessage.Role.TOOL, StoredMessage.Role.ASSISTANT);
        assertThat(JSON.readTree(history().get(2).content())).isEqualTo(JSON.readTree("{\"id\":\"A1\",\"status\":\"enviado\"}"));
        assertThat(audit.query(new AuditQuery(threadId, null, null, "tool_call", null, 10))).singleElement().satisfies(e -> {
            assertThat(e.toolName()).isEqualTo("consultar_pedido");
            assertThat(e.outcome()).isEqualTo("flow");
            assertThat(e.latencyMs()).isNotNull();
            assertThat(e.toString()).doesNotContain("A1");
        });
        assertThat(flows.executions(lookup().id(), false, 10)).anyMatch(e -> threadId.equals(e.threadId()) && "call_1".equals(e.toolCallId())
                && Integer.valueOf(1).equals(e.flowVersion()));
    }

    @Test
    void notDeclaredIsNotOffered() {
        model.enqueueText("Não sei.");
        runner.run(threadId, config(), RunContext.sync());
        assertThat(model.requests().getFirst().toolSpecifications()).extracting(ToolSpecification::name).doesNotContain("consultar_pedido");
        assertThat(policy.resolve(List.of(declared("consultar_pedido"))).clientTools()).isEmpty();
    }

    @Test
    void unpublishedFlowIsLeftOutOfTheRun() {
        Flow temp = publish("pedido_temporario", "[{\"id\":\"out\",\"type\":\"tool-output\",\"config\":{}}]", "[{\"source\":\"trigger\",\"target\":\"out\"}]");
        assertThat(policy.resolve(List.of(declared("pedido_temporario"))).clientTools()).isEmpty();
        flows.unpublish(temp.id());
        AssistantToolPolicy.ExecutionTools tools = policy.resolve(List.of(declared("pedido_temporario")));
        assertThat(tools.clientTools()).isEmpty();
        assertThat(tools.flowTools().allows("pedido_temporario")).isFalse();
    }

    @Test
    void aDeclaredDraftIsNotOfferedAndTheRunEndsWithoutRequiresAction() {
        FlowViews.Request request = JSON.readValue("{" + TRIGGER.formatted("pedido_rascunho")
                + ",\"nodes\":[{\"id\":\"out\",\"type\":\"tool-output\",\"config\":{}}],\"edges\":[{\"source\":\"trigger\",\"target\":\"out\"}]}",
                FlowViews.Request.class);
        if (flows.declaredBy("pedido_rascunho").isEmpty()) {
            flows.create(request);
        }
        model.enqueueText("Ainda não consigo consultar.");

        RunOutcome outcome = runner.run(threadId, config("pedido_rascunho"), RunContext.sync());

        assertThat(model.requests().getFirst().toolSpecifications()).extracting(ToolSpecification::name).doesNotContain("pedido_rascunho");
        assertThat(outcome).isInstanceOf(RunOutcome.MessageOutcome.class);
    }

    @Test
    void flowAndClientToolInTheSameTurn() {
        model.enqueueToolCalls(call("call_1", "consultar_pedido", "{\"id\":\"A1\"}"), call("call_2", "abrir_chamado", "{}"));

        RunOutcome outcome = runner.run(threadId, config("consultar_pedido", "abrir_chamado"), RunContext.sync());

        assertThat(outcome).isInstanceOfSatisfying(RunOutcome.ToolCallsOutcome.class,
                o -> assertThat(o.pending()).extracting(ToolCall::name).containsExactly("abrir_chamado"));
        assertThat(history()).filteredOn(m -> m.role() == StoredMessage.Role.TOOL).singleElement()
                .satisfies(m -> assertThat(m.toolName()).isEqualTo("consultar_pedido"));
    }

    @Test
    void flowErrorIsTheResultAndTheModelIsCalledAgain() {
        publish("pedido_quebrado", "[{\"id\":\"http\",\"type\":\"http-request\",\"config\":{\"url\":\"http://169.254.169.254/\"}},"
                + "{\"id\":\"out\",\"type\":\"tool-output\",\"config\":{}}]", "[{\"source\":\"trigger\",\"target\":\"http\"},{\"source\":\"http\",\"target\":\"out\"}]");
        model.enqueueToolCalls(call("call_1", "pedido_quebrado", "{\"id\":\"A1\"}"));
        model.enqueueText("Não consegui consultar.");

        RunOutcome outcome = runner.run(threadId, config("pedido_quebrado"), RunContext.sync());

        assertThat(outcome).isInstanceOf(RunOutcome.MessageOutcome.class);
        assertThat(model.calls()).isEqualTo(2);
        assertThat(JSON.readTree(history().get(2).content()).get("error").asString()).contains("Blocked destination");
    }

    @Test
    void cancellingDuringTheFlowStopsBeforeTheNextNode() {
        Flow slow = publish("pedido_lento", "[{\"id\":\"http\",\"type\":\"http-request\",\"config\":{\"url\":\"http://localhost:"
                        + api.getAddress().getPort() + "/slow\"}},{\"id\":\"after\",\"type\":\"set\",\"config\":{\"operations\":[]}},"
                        + "{\"id\":\"out\",\"type\":\"tool-output\",\"config\":{}}]",
                "[{\"source\":\"trigger\",\"target\":\"http\"},{\"source\":\"http\",\"target\":\"after\"},{\"source\":\"after\",\"target\":\"out\"}]");
        model.enqueueToolCalls(call("call_1", "pedido_lento", "{\"id\":\"A1\"}"));

        RunOutcome outcome = runner.run(threadId, config("pedido_lento"), new RunContext("run_cancel", null, cancel::get, 0));

        assertThat(outcome).isInstanceOf(RunOutcome.CancelledOutcome.class);
        assertThat(model.calls()).isEqualTo(1);
        FlowExecution execution = flows.executions(slow.id(), false, 1).getFirst();
        assertThat(execution.steps()).extracting(FlowExecution.Step::nodeId).containsExactly("trigger", "http");
        assertThat(execution.result()).contains("cancelled before node 'after'");
    }

    @Test
    void theSameToolCallRunsOnce() {
        Flow flow = lookup();
        int before = flows.executions(flow.id(), false, 200).size();
        FlowTools.Call c = new FlowTools.Call(threadId, "run_once", "call_once", () -> false);
        String first = flowTools.execute("consultar_pedido", "{\"id\":\"A1\"}", c);
        String second = flowTools.execute("consultar_pedido", "{\"id\":\"OTHER\"}", c);
        assertThat(second).isEqualTo(first);
        assertThat(flows.executions(flow.id(), false, 200)).hasSize(before + 1);
    }

    @Test
    void chatWithoutAssistantGetsNoFlowTool() {
        model.enqueueText("Olá.");
        chat.chat(conversations.create(), "oi", null);
        assertThat(model.requests().getFirst().toolSpecifications()).extracting(ToolSpecification::name).doesNotContain("consultar_pedido");
    }
}
