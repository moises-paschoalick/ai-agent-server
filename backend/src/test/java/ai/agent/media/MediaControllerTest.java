package ai.agent.media;

import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.support.StubChatModel;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MediaControllerTest {

    private static final String PNG_BASE64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private ConversationStore conversations;
    @Autowired
    private WebApplicationContext context;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter securityFilterChain;

    @BeforeEach
    void setUp() {
        model.reset();
    }

    /** Sends a message with the PNG through /chat and returns the media path the history gives. */
    private String[] chatWithImage() throws Exception {
        String thread = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(),
                "$.conversation_id");
        model.enqueueText("Um pixel.");
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON).content("{\"conversation_id\":\"" + thread
                + "\",\"prompt\":\"o que é?\",\"images\":[\"data:image/png;base64," + PNG_BASE64 + "\"]}"))
                .andExpect(status().isOk());
        String path = JsonPath.read(mvc.perform(get("/threads/{id}/history", thread)).andReturn().getResponse()
                .getContentAsString(), "$[0].images[0]");
        return new String[] {thread, path};
    }

    @Test
    void imageOfAMessageIsServedWithItsTypeAndALongPrivateCache() throws Exception {
        String path = chatWithImage()[1];

        mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().longValue("Content-Length", Base64.getDecoder().decode(PNG_BASE64).length))
                .andExpect(header().string("Cache-Control", containsString("private")))
                .andExpect(header().string("Cache-Control", containsString("immutable")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(Base64.getDecoder().decode(PNG_BASE64)));
    }

    @Test
    void unknownIdIsNotFound() throws Exception {
        mvc.perform(get("/media/med_nao_existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("not_found"));
    }

    @Test
    void needsTheApiKey() throws Exception {
        String path = chatWithImage()[1];
        MockMvc anonymous = MockMvcBuilders.webAppContextSetup(context).addFilters(securityFilterChain).build();

        anonymous.perform(get(path)).andExpect(status().isUnauthorized());
    }

    @Test
    void noUploadRoute() throws Exception {
        int postStatus = mvc.perform(post("/media").contentType(MediaType.IMAGE_PNG).content(new byte[] {1}))
                .andReturn().getResponse().getStatus();
        int putStatus = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/media/med_x").contentType(MediaType.IMAGE_PNG).content(new byte[] {1}))
                .andReturn().getResponse().getStatus();

        assertThat(postStatus / 100).as("POST /media status class").isNotEqualTo(2);
        assertThat(putStatus / 100).as("PUT /media status class").isNotEqualTo(2);
    }

    @Test
    void deletingTheSyncThreadDeletesItsMedia() throws Exception {
        String[] sent = chatWithImage();

        mvc.perform(delete("/threads/{id}", sent[0])).andExpect(status().isOk());

        mvc.perform(get(sent[1])).andExpect(status().isNotFound());
    }

    @Test
    void deletingTheV1ThreadDeletesItsMedia() throws Exception {
        String thread = conversations.create();
        conversations.append(thread, StoredMessage.user(thread, "x",
                List.of(ai.agent.memory.MessageImage.inline("image/png", PNG_BASE64))));
        String mediaId = conversations.messages(thread).getFirst().images().getFirst().mediaId();
        mvc.perform(get("/media/{id}", mediaId)).andExpect(status().isOk());

        mvc.perform(delete("/v1/threads/{id}", thread)).andExpect(status().isOk());

        mvc.perform(get("/media/{id}", mediaId)).andExpect(status().isNotFound());
    }
}
