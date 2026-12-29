package ai.agent.api.v1;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditQuery;
import ai.agent.support.FakeApify;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** YouTube videos in /knowledge-bases, and how they look in the files and vector stores of /v1. */
class YoutubeDocumentsApiTest extends KnowledgeApi {

    private static final FakeApify APIFY = new FakeApify();
    private static final String LINK = "https://www.youtube.com/watch?v=n1nBkfJDyZA";

    @DynamicPropertySource
    static void apify(DynamicPropertyRegistry registry) {
        registry.add("agent.apify.api-url", APIFY::url);
        registry.add("agent.apify.token", () -> FakeApify.TOKEN);
    }

    private String id;
    private String documents;

    @BeforeEach
    void createBase() throws Exception {
        APIFY.reset();
        id = base("Vídeos");
        documents = "/knowledge-bases/" + id + "/documents";
    }

    @AfterEach
    void release() {
        APIFY.hold = false;
    }

    @Test
    void aVideoIsADocumentWithItsTitleAndLink() throws Exception {
        APIFY.hold = true;
        String file = read(post(documents, video("https://youtu.be/n1nBkfJDyZA?t=9")).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.name").value("YouTube n1nBkfJDyZA")).andExpect(jsonPath("$.status").value("in_progress"))
                .andExpect(jsonPath("$.source_url").value(LINK)), "$.id");
        // Seen by the OpenAI routes while the text does not come
        get("/v1/files/" + file).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("uploaded")).andExpect(jsonPath("$.bytes").value(0));
        get("/v1/files/" + file + "/content").andExpect(status().isOk()).andExpect(content().bytes(new byte[0]));
        get("/v1/vector_stores/" + id).andExpect(jsonPath("$.status").value("in_progress")).andExpect(jsonPath("$.file_counts.in_progress").value(1));
        get("/v1/vector_stores/" + id + "/files/" + file).andExpect(jsonPath("$.status").value("in_progress"));

        APIFY.hold = false;
        settled(id);

        get(documents).andExpect(jsonPath("$.data[0].status").value("completed")).andExpect(jsonPath("$.data[0].name").value(APIFY.title))
                .andExpect(jsonPath("$.data[0].source_url").value(LINK));
        get("/v1/files/" + file).andExpect(jsonPath("$.status").value("processed")).andExpect(jsonPath("$.filename").value(APIFY.title));
        get("/v1/files/" + file + "/content").andExpect(content().bytes(utf8(APIFY.text)));
        post("/v1/vector_stores/" + id + "/search", "{\"query\":\"sofá retrátil\"}").andExpect(jsonPath("$.data[*].filename").value(hasItem(APIFY.title)));
        await().until(() -> audit.query(new AuditQuery(null, null, null, AuditEvent.TRANSCRIPT_CALL, null, 10)).size() == 1);
    }

    @Test
    void theSameVideoIsRefusedWithoutPayingAgain() throws Exception {
        String file = read(post(documents, video(LINK)), "$.id");
        settled(id);

        post(documents, video("https://www.youtube.com/shorts/n1nBkfJDyZA")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.message").value(containsString(file)));
        assertThat(APIFY.requests).hasSize(1);
        get(documents).andExpect(jsonPath("$.data", hasSize(1)));

        delete(documents + "/" + file).andExpect(status().isOk());
        post(documents, video(LINK)).andExpect(status().isAccepted());
        settled(id);
    }

    @Test
    void twoRequestsAtOnceAddTheVideoOnce() throws Exception {
        Callable<Integer> send = () -> post(documents, video(LINK)).andReturn().getResponse().getStatus();
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            List<Integer> statuses = pool.invokeAll(java.util.Collections.nCopies(6, send)).stream().map(Future::resultNow).toList();
            assertThat(statuses).containsOnlyOnce(202).filteredOn(s -> s == 409).hasSize(5);
        }
        settled(id);
        assertThat(APIFY.requests).hasSize(1);
    }

    @Test
    void whatIsNotAVideoIsRefusedWithoutACall() throws Exception {
        for (String link : new String[]{"https://www.youtube.com/playlist?list=PL1", "https://youtube.com.exemplo.com/watch?v=n1nBkfJDyZA", ""}) {
            post(documents, video(link)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.param").value("youtube_url"));
        }
        post(documents, "{\"youtube_url\":\"" + LINK + "\",\"text\":\"x\"}").andExpect(status().isBadRequest());
        post(documents, "{\"youtube_url\":\"" + LINK + "\",\"language\":\"português\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.param").value("language"));
        post("/knowledge-bases/vs_nenhuma/documents", video(LINK)).andExpect(status().isNotFound());
        get(documents).andExpect(jsonPath("$.data", hasSize(0)));
        assertThat(APIFY.paths).isEmpty();
    }

    @Test
    void aVideoWithoutCaptionsSaysSo() throws Exception {
        APIFY.videoStatus = "no_transcript";
        post(documents, video(LINK)).andExpect(status().isAccepted());
        settled(id);
        get(documents).andExpect(jsonPath("$.data[0].status").value("failed")).andExpect(jsonPath("$.data[0].error_code").value("transcript_unavailable"))
                .andExpect(jsonPath("$.data[0].error").value(containsString("Paste text"))).andExpect(jsonPath("$.data[0].chunks").value(0));
        get("/knowledge-bases/status").andExpect(jsonPath("$.youtube_available").value(true));
    }

    private static String video(String link) {
        return "{\"youtube_url\":\"" + link + "\"}";
    }
}
