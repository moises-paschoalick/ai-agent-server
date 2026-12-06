package ai.agent.api.v1;

import ai.agent.support.StubChatModel;
import ai.agent.support.StubImageModel;
import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.agent.tool.ToolSpecification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static ai.agent.support.StubChatModel.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** generate_image through the contracts: /chat (with and without streaming), history, /v1 runs and the catalog. */
@SpringBootTest(properties = "test.image.stub=true")
@AutoConfigureMockMvc
class GenerateImageApiTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StubChatModel model;
    @Autowired
    private StubImageModel images;

    private RunsApi api;
    private String conversation;

    @BeforeEach
    void setUp() throws Exception {
        model.reset();
        images.reset();
        api = new RunsApi(mvc);
        conversation = JsonPath.read(mvc.perform(post("/threads")).andReturn().getResponse().getContentAsString(),
                "$.conversation_id");
    }

    private String chat(String prompt, boolean stream) {
        return "{\"conversation_id\":\"" + conversation + "\",\"prompt\":\"" + prompt + "\"" + (stream ? ",\"stream\":true" : "") + "}";
    }

    private List<String> offeredTools() {
        return model.lastRequest().toolSpecifications().stream().map(ToolSpecification::name).toList();
    }

    @Test
    void chatAnswerCarriesTheGeneratedImage() throws Exception {
        model.enqueueToolCalls(call("call_1", "generate_image", "{\"prompt\":\"an orange cat\"}"));
        model.enqueueText("Pronto.");

        String body = mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON).content(chat("desenhe um gato", false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("message"))
                .andExpect(jsonPath("$.content").value("Pronto."))
                .andExpect(jsonPath("$.images[0]").value(matchesPattern("/media/med_[A-Za-z0-9]{24}")))
                .andReturn().getResponse().getContentAsString();
        String path = JsonPath.read(body, "$.images[0]");

        assertThat(model.requests().getFirst().toolSpecifications()).extracting(ToolSpecification::name).contains("generate_image");
        mvc.perform(get(path)).andExpect(status().isOk()).andExpect(content().bytes(StubImageModel.PNG));
        mvc.perform(get("/threads/{id}/history", conversation))
                .andExpect(jsonPath("$[1].role").value("assistant"))
                .andExpect(jsonPath("$[1].images[0]").value(path));
    }

    @Test
    void streamingMessageEventCarriesTheImages() throws Exception {
        model.enqueueToolCalls(call("call_1", "generate_image", "{\"prompt\":\"cat\"}"));
        model.enqueueText("Pronto.");

        String body = mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON).content(chat("desenhe", true)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        String[] blocks = body.strip().split("\n\n");
        String last = blocks[blocks.length - 1];
        assertThat(last).startsWith("event: message");
        String data = last.substring(last.indexOf("data: ") + 6);
        assertThat(JsonPath.<String>read(data, "$.images[0]")).startsWith("/media/med_");
    }

    @Test
    void textOnlyAnswerHasNoImagesField() throws Exception {
        model.enqueueText("Olá.");

        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON).content(chat("oi", false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images").doesNotExist());
        assertThat(offeredTools()).contains("generate_image");
    }

    @Test
    void v1RunWithADeclaringAssistantCompletesWithTheImage() throws Exception {
        String assistant = JsonPath.read(api.body(api.postJson("/v1/assistants", "{\"model\":\"stub:stub-model\",\"tools\":["
                + "{\"type\":\"function\",\"function\":{\"name\":\"generate_image\"}}]}")), "$.id");
        String thread = JsonPath.read(api.body(api.postJson("/v1/threads",
                "{\"messages\":[{\"role\":\"user\",\"content\":\"desenhe um gato\"}]}")), "$.id");
        model.enqueueToolCalls(call("call_1", "generate_image", "{\"prompt\":\"cat\"}"));
        model.enqueueText("Aqui está.");

        String run = api.run(thread, assistant);
        api.awaitStatus(thread, run, "completed");

        mvc.perform(get("/v1/threads/{t}/messages", thread))
                .andExpect(jsonPath("$.data[0].role").value("assistant"))
                .andExpect(jsonPath("$.data[0].content[0].text.value").value("Aqui está."))
                .andExpect(jsonPath("$.data[0].content[1].type").value("image_url"))
                .andExpect(jsonPath("$.data[0].content[1].image_url.url").value(matchesPattern("data:image/png;base64,.+")));
    }

    @Test
    void assistantWithoutTheDeclarationDoesNotGetIt() throws Exception {
        String assistant = api.assistant("");
        String thread = api.thread();
        model.enqueueText("Não sei desenhar.");

        api.awaitStatus(thread, api.run(thread, assistant), "completed");

        assertThat(offeredTools()).contains("calculate").doesNotContain("generate_image");
    }

    @Test
    void catalogListsItAsInternalAndProtectsTheName() throws Exception {
        mvc.perform(get("/tools"))
                .andExpect(jsonPath("$[?(@.name=='generate_image')].kind").value("internal"));
        mvc.perform(get("/tools/generate_image")).andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("internal"));
        mvc.perform(post("/tools").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"generate_image\"}"))
                .andExpect(status().isConflict());
        mvc.perform(put("/tools/generate_image").contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"x\"}"))
                .andExpect(status().isConflict());
        mvc.perform(delete("/tools/generate_image"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("conflict"));
        mvc.perform(get("/tools")).andExpect(jsonPath("$[?(@.name=='generate_image')]").isNotEmpty());
    }
}
