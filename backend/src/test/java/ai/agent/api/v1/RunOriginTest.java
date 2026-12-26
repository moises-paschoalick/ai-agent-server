package ai.agent.api.v1;

import ai.agent.audit.AuditContext;
import ai.agent.runs.Run;
import ai.agent.runs.RunStore;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import ai.agent.security.PlaygroundKeyFiles;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Every run records where it came from (by the key and the route, never by the metadata) and the hash of the key. */
@SpringBootTest(properties = {
        "agent.api-keys=" + RunOriginTest.CLIENT_KEY})
class RunOriginTest {

    static final String CLIENT_KEY = "client-key-origin-0123456789abc";
    static final String PLAYGROUND_KEY = "playground-key-origin-0123456789";

    @DynamicPropertySource
    static void playgroundKey(DynamicPropertyRegistry registry) {
        registry.add("agent.playground-key-file", () -> PlaygroundKeyFiles.write(PLAYGROUND_KEY));
    }

    @Autowired
    private WebApplicationContext context;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter securityFilterChain;
    @Autowired
    private StubChatModel model;
    @Autowired
    private RunStore runs;

    private MockMvc client;
    private MockMvc playground;

    @BeforeEach
    void setUp() {
        model.reset();
        client = withKey(CLIENT_KEY);
        playground = withKey(PLAYGROUND_KEY);
    }

    private MockMvc withKey(String key) {
        return MockMvcBuilders.webAppContextSetup(context).addFilters(securityFilterChain)
                .defaultRequest(get("/").header(HttpHeaders.AUTHORIZATION, "Bearer " + key)).build();
    }

    private String chat(MockMvc mvc, String threadId, String prompt) throws Exception {
        return mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"" + prompt + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String newThread(MockMvc mvc) throws Exception {
        return JsonPath.read(mvc.perform(post("/threads")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.conversation_id");
    }

    private Run onlyRun(String threadId) {
        List<Run> found = runs.forThread(threadId);
        assertThat(found).hasSize(1);
        return found.get(0);
    }

    private String firstUserMessage(RunsApi api, String threadId) throws Exception {
        String messages = api.body(api.mvc().perform(get("/v1/threads/{t}/messages", threadId).param("order", "asc")));
        return JsonPath.read(messages, "$.data[0].id");
    }

    @Test
    void theChatWithThePlaygroundKeyIsAPlaygroundRun() throws Exception {
        String threadId = newThread(playground);
        model.enqueueText("Olá!");
        chat(playground, threadId, "oi");

        Run run = onlyRun(threadId);
        assertThat(run.origin()).isEqualTo(Run.ORIGIN_PLAYGROUND);
        assertThat(run.entry()).isEqualTo(Run.ENTRY_CHAT);
        assertThat(run.caller()).isEqualTo(AuditContext.hash(PLAYGROUND_KEY));
        assertThat(run.userMessageId()).startsWith("msg_").isEqualTo(run.metadata().get("user_message_id"));
        assertThat(run.metadata()).containsEntry("source", "playground");
    }

    @Test
    void theChatWithAClientKeyIsAnApiRunThatStillSaysPlaygroundInItsMetadata() throws Exception {
        String threadId = newThread(client);
        model.enqueueText("Olá!");
        String answer = chat(client, threadId, "oi");

        Run run = onlyRun(threadId);
        assertThat(run.origin()).isEqualTo(Run.ORIGIN_API);
        assertThat(run.entry()).isEqualTo(Run.ENTRY_CHAT);
        assertThat(run.caller()).isEqualTo(AuditContext.hash(CLIENT_KEY));
        assertThat(run.metadata()).containsEntry("source", "playground");
        assertThat(answer).doesNotContain(CLIENT_KEY);
    }

    @Test
    void aV1RunIsAnApiRunEvenWithThePlaygroundMetadataOrThePlaygroundKey() throws Exception {
        for (MockMvc mvc : List.of(client, playground)) {
            RunsApi api = new RunsApi(mvc);
            String assistantId = api.assistant("");
            String threadId = api.thread();
            model.enqueueText("A caminho.");
            String created = api.body(api.createRun(threadId,
                    "{\"assistant_id\":\"" + assistantId + "\",\"metadata\":{\"source\":\"playground\"}}").andExpect(status().isOk()));
            api.awaitStatus(threadId, JsonPath.read(created, "$.id"), "completed");

            Run run = onlyRun(threadId);
            String key = mvc == client ? CLIENT_KEY : PLAYGROUND_KEY;
            assertThat(run.origin()).isEqualTo(Run.ORIGIN_API);
            assertThat(run.entry()).isEqualTo(Run.ENTRY_V1);
            assertThat(run.caller()).isEqualTo(AuditContext.hash(key));
            assertThat(run.userMessageId()).isEqualTo(firstUserMessage(api, threadId));
            assertThat(created).doesNotContain(key).doesNotContain("\"origin\"").doesNotContain("\"caller\"");
        }
    }

    @Test
    void aV1RunWithThePlaygroundMetadataStillBlocksTheChat() throws Exception {
        RunsApi api = new RunsApi(client);
        String assistantId = api.assistant("");
        String threadId = api.thread();
        model.enqueueToolCalls(call("call_1", "get_order_status", "{\"order_id\":\"A-1001\"}"));
        String created = api.body(api.createRun(threadId,
                "{\"assistant_id\":\"" + assistantId + "\",\"metadata\":{\"source\":\"playground\"}}").andExpect(status().isOk()));
        String runId = JsonPath.read(created, "$.id");
        api.awaitStatus(threadId, runId, "requires_action");

        client.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversation_id\":\"" + threadId + "\",\"prompt\":\"oi\"}")).andExpect(status().isBadRequest());
        assertThat(api.runStatus(threadId, runId)).isEqualTo("requires_action");
    }

    @Test
    void theUserMessageOfARunIsTheLastOneAfterTheAdditionalMessages() throws Exception {
        RunsApi api = new RunsApi(client);
        String assistantId = api.assistant("");

        // Thread created together with the run
        model.enqueueText("A caminho.");
        String created = api.body(api.postJson("/v1/threads/runs", "{\"assistant_id\":\"" + assistantId
                + "\",\"thread\":{\"messages\":[{\"role\":\"user\",\"content\":\"cadê o A-1001?\"}]}}").andExpect(status().isOk()));
        String threadId = JsonPath.read(created, "$.thread_id");
        api.awaitStatus(threadId, JsonPath.read(created, "$.id"), "completed");
        assertThat(onlyRun(threadId).userMessageId()).isEqualTo(firstUserMessage(api, threadId));

        // The additional message is the one answered, not the earlier one
        String withHistory = api.thread();
        model.enqueueText("Ok.");
        String second = api.body(api.createRun(withHistory, "{\"assistant_id\":\"" + assistantId
                + "\",\"additional_messages\":[{\"role\":\"user\",\"content\":\"e o A-1002?\"}]}").andExpect(status().isOk()));
        api.awaitStatus(withHistory, JsonPath.read(second, "$.id"), "completed");
        String messages = api.body(client.perform(get("/v1/threads/{t}/messages", withHistory).param("order", "asc")));
        List<String> users = JsonPath.read(messages, "$.data[?(@.role == 'user')].id");
        assertThat(onlyRun(withHistory).userMessageId()).isEqualTo(users.get(users.size() - 1)).isNotEqualTo(users.get(0));

        // No user message at all
        String empty = JsonPath.read(api.body(api.postJson("/v1/threads", "{}").andExpect(status().isOk())), "$.id");
        model.enqueueText("Olá.");
        String third = api.body(api.createRun(empty, "{\"assistant_id\":\"" + assistantId + "\"}").andExpect(status().isOk()));
        api.awaitStatus(empty, JsonPath.read(third, "$.id"), "completed");
        assertThat(onlyRun(empty).userMessageId()).isNull();
    }
}
