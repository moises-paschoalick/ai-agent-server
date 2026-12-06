package ai.agent.api.v1;

import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ThreadsAndMessagesControllerTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ConversationStore conversations;

    private ResultActions postJson(String path, String json, Object... vars) throws Exception {
        return mvc.perform(post(path, vars).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String newThread() throws Exception {
        return JsonPath.read(mvc.perform(post("/v1/threads")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions addMessage(String threadId, String json) throws Exception {
        return postJson("/v1/threads/{id}/messages", json, threadId);
    }

    @Test
    void emptyThread() throws Exception {
        mvc.perform(post("/v1/threads"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(matchesPattern("^thread_[A-Za-z0-9]{24}$")))
                .andExpect(jsonPath("$.object").value("thread"))
                .andExpect(jsonPath("$.created_at").isNumber())
                .andExpect(jsonPath("$.metadata").isEmpty())
                .andExpect(jsonPath("$.tool_resources").isMap())
                .andExpect(jsonPath("$.tool_resources").isEmpty());
    }

    @Test
    void threadWithInitialMessagesAndMetadata() throws Exception {
        String body = postJson("/v1/threads", """
                {"metadata":{"user":"u-1"},"messages":[{"role":"user","content":"um"},{"role":"user","content":"dois"}]}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metadata.user").value("u-1"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.id");

        mvc.perform(get("/v1/threads/{id}/messages", id).param("order", "asc"))
                .andExpect(jsonPath("$.data[0].content[0].text.value").value("um"))
                .andExpect(jsonPath("$.data[1].content[0].text.value").value("dois"));
    }

    @Test
    void invalidInitialMessageCreatesNoThread() throws Exception {
        int before = conversations.ids().size();
        postJson("/v1/threads", "{\"messages\":[{\"role\":\"system\",\"content\":\"x\"}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("role"));
        org.assertj.core.api.Assertions.assertThat(conversations.ids()).hasSize(before);
    }

    @Test
    void syncThreadIsVisibleInV1() throws Exception {
        String id = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(), "$.conversation_id");
        mvc.perform(get("/v1/threads/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.object").value("thread"))
                .andExpect(jsonPath("$.metadata").isEmpty());
    }

    @Test
    void metadataUpdateAndDelete() throws Exception {
        String id = newThread();
        postJson("/v1/threads/{id}", "{\"metadata\":{\"user\":\"u-1\"}}", id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metadata.user").value("u-1"));

        mvc.perform(delete("/v1/threads/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.object").value("thread.deleted"))
                .andExpect(jsonPath("$.deleted").value(true));
        mvc.perform(get("/v1/threads/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.message").value("No thread found with id '" + id + "'."))
                .andExpect(jsonPath("$.error.type").value("invalid_request_error"));
    }

    @Test
    void messageObjectFromString() throws Exception {
        String id = newThread();
        String body = addMessage(id, "{\"role\":\"user\",\"content\":\"Olá\",\"metadata\":{\"k\":\"v\"}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(matchesPattern("^msg_[A-Za-z0-9]{24}$")))
                .andExpect(jsonPath("$.object").value("thread.message"))
                .andExpect(jsonPath("$.thread_id").value(id))
                .andExpect(jsonPath("$.role").value("user"))
                .andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.incomplete_details").isEmpty())
                .andExpect(jsonPath("$.incomplete_at").isEmpty())
                .andExpect(jsonPath("$.content[0].type").value("text"))
                .andExpect(jsonPath("$.content[0].text.value").value("Olá"))
                .andExpect(jsonPath("$.content[0].text.annotations").isEmpty())
                .andExpect(jsonPath("$.assistant_id").isEmpty())
                .andExpect(jsonPath("$.run_id").isEmpty())
                .andExpect(jsonPath("$.attachments").isEmpty())
                .andExpect(jsonPath("$.metadata.k").value("v"))
                .andReturn().getResponse().getContentAsString();
        assertThat((Object) JsonPath.read(body, "$.completed_at")).isEqualTo(JsonPath.read(body, "$.created_at"));
    }

    @Test
    void textPartsAreJoined() throws Exception {
        addMessage(newThread(), "{\"role\":\"user\",\"content\":[{\"type\":\"text\",\"text\":\"a\"},{\"type\":\"text\",\"text\":\"b\"}]}")
                .andExpect(jsonPath("$.content[0].text.value").value("a\nb"));
    }

    @Test
    void unsupportedContentIsRejected() throws Exception {
        String id = newThread();
        addMessage(id, "{\"role\":\"user\",\"content\":[{\"type\":\"image_file\",\"image_file\":{\"file_id\":\"f\"}}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value("Content type 'image_file' is not supported."));
        addMessage(id, "{\"role\":\"user\",\"content\":\"x\",\"attachments\":[{\"file_id\":\"f\"}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("attachments"));
        addMessage(id, "{\"role\":\"tool\",\"content\":\"x\"}").andExpect(status().isBadRequest());
        addMessage(id, "{\"role\":\"user\",\"content\":\"\"}").andExpect(status().isBadRequest());
    }

    @Test
    void onlyVisibleMessagesAndLatestFirst() throws Exception {
        String id = conversations.create();
        ToolCall call = new ToolCall("call_1", "get_current_datetime", "{}");
        conversations.append(id, StoredMessage.user(id, "que horas são?"));
        conversations.append(id, StoredMessage.assistantToolCalls(id, "", List.of(call), "turn", null, null));
        conversations.append(id, StoredMessage.toolResult(id, call, "14h", "turn", null));
        conversations.append(id, StoredMessage.assistantText(id, "São 14h.", "run_1", "asst_1"));

        mvc.perform(get("/v1/threads/{id}/messages", id).param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.object").value("list"))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].content[0].text.value").value("São 14h."))
                .andExpect(jsonPath("$.data[0].assistant_id").value("asst_1"))
                .andExpect(jsonPath("$.data[0].run_id").value("run_1"))
                .andExpect(jsonPath("$.data[1].content[0].text.value").value("que horas são?"))
                .andExpect(jsonPath("$.has_more").value(false));

        mvc.perform(get("/v1/threads/{id}/messages", id).param("run_id", "run_1"))
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void paginationWithAfterAndSingleMessage() throws Exception {
        String id = newThread();
        for (String text : List.of("a", "b", "c")) {
            addMessage(id, "{\"role\":\"user\",\"content\":\"" + text + "\"}");
        }
        String first = mvc.perform(get("/v1/threads/{id}/messages", id).param("limit", "2"))
                .andExpect(jsonPath("$.has_more").value(true))
                .andExpect(jsonPath("$.data[0].content[0].text.value").value("c"))
                .andReturn().getResponse().getContentAsString();
        String lastId = JsonPath.read(first, "$.last_id");

        mvc.perform(get("/v1/threads/{id}/messages", id).param("limit", "2").param("after", lastId))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].content[0].text.value").value("a"))
                .andExpect(jsonPath("$.has_more").value(false));

        mvc.perform(get("/v1/threads/{id}/messages/{msg}", id, lastId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].text.value").value("b"));
        mvc.perform(get("/v1/threads/{id}/messages/{msg}", id, "msg_nao_existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.message").value("No message found with id 'msg_nao_existe'."));
        mvc.perform(get("/v1/threads/{id}/messages", id).param("limit", "101")).andExpect(status().isBadRequest());
    }

    @Test
    void extraOpenAiHeadersDoNotChangeTheResult() throws Exception {
        String id = newThread();
        addMessage(id, "{\"role\":\"user\",\"content\":\"oi\"}");

        String plain = mvc.perform(get("/v1/threads/{id}/messages", id)).andReturn().getResponse().getContentAsString();
        mvc.perform(get("/v1/threads/{id}/messages", id)
                        .header("OpenAI-Beta", "assistants=v2")
                        .header("OpenAI-Organization", "org-test")
                        .header("OpenAI-Project", "proj-test"))
                .andExpect(status().isOk())
                .andExpect(content().json(plain));
        mvc.perform(post("/v1/threads").header("OpenAI-Beta", "assistants=v2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.object").value("thread"));
    }

    private static final String PNG = "data:image/png;base64,iVBORw0KGgo=";

    @Test
    void userMessageWithTextAndImage() throws Exception {
        String id = newThread();
        addMessage(id, "{\"role\":\"user\",\"content\":[{\"type\":\"text\",\"text\":\"o que é isto?\"},"
                + "{\"type\":\"image_url\",\"image_url\":{\"url\":\"" + PNG + "\",\"detail\":\"high\"}}]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].type").value("text"))
                .andExpect(jsonPath("$.content[0].text.value").value("o que é isto?"))
                .andExpect(jsonPath("$.content[0].image_url").doesNotExist())
                .andExpect(jsonPath("$.content[1].type").value("image_url"))
                .andExpect(jsonPath("$.content[1].image_url.url").value(PNG))
                .andExpect(jsonPath("$.content[1].image_url.detail").value("auto"))
                .andExpect(jsonPath("$.content[1].text").doesNotExist());

        assertThat(conversations.messages(id).getFirst().images()).singleElement()
                .satisfies(i -> assertThat(i.inMediaStore()).as("stored as media").isTrue());
        mvc.perform(get("/v1/threads/{id}/messages", id))
                .andExpect(jsonPath("$.data[0].content[1].image_url.url").value(PNG));
    }

    @Test
    void userMessageWithOnlyAnImageHasOnlyTheImagePart() throws Exception {
        addMessage(newThread(), "{\"role\":\"user\",\"content\":[{\"type\":\"image_url\",\"image_url\":{\"url\":\"" + PNG + "\"}}]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].type").value("image_url"));
    }

    @Test
    void imagesThatCannotBeAccepted() throws Exception {
        String id = newThread();
        addMessage(id, "{\"role\":\"user\",\"content\":[{\"type\":\"image_url\",\"image_url\":{\"url\":\"https://exemplo.com/foto.png\"}}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("content"));
        addMessage(id, "{\"role\":\"assistant\",\"content\":[{\"type\":\"image_url\",\"image_url\":{\"url\":\"" + PNG + "\"}}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("content"));
        addMessage(id, "{\"role\":\"user\",\"content\":[{\"type\":\"image_url\",\"image_url\":{\"url\":\"data:image/bmp;base64,Qk0=\"}}]}")
                .andExpect(status().isBadRequest());
        addMessage(id, "{\"role\":\"user\",\"content\":[{\"type\":\"image_url\"}]}")
                .andExpect(status().isBadRequest());

        assertThat(conversations.messages(id)).isEmpty();
    }

    @Test
    void threadWithAnInvalidImageIsNotCreated() throws Exception {
        int before = conversations.ids().size();
        postJson("/v1/threads", "{\"messages\":[{\"role\":\"user\",\"content\":[{\"type\":\"image_url\","
                + "\"image_url\":{\"url\":\"data:image/bmp;base64,Qk0=\"}}]}]}")
                .andExpect(status().isBadRequest());

        assertThat(conversations.ids()).hasSize(before);
    }

    @Test
    void threadCreatedWithAnImageMessage() throws Exception {
        String id = JsonPath.read(postJson("/v1/threads", "{\"messages\":[{\"role\":\"user\",\"content\":[{\"type\":\"image_url\","
                + "\"image_url\":{\"url\":\"" + PNG + "\"}}]}]}").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.id");

        assertThat(conversations.messages(id).getFirst().images()).singleElement()
                .satisfies(i -> assertThat(i.inMediaStore()).as("stored as media").isTrue());
    }
}
