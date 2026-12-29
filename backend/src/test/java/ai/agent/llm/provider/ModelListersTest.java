package ai.agent.llm.provider;

import ai.agent.llm.DiscoveredModel;
import ai.agent.llm.ModelListException;
import ai.agent.llm.ModelPricing;
import ai.agent.llm.ModelScores;
import ai.agent.llm.ProviderSettings;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.model.catalog.ModelDescription;
import dev.langchain4j.model.catalog.ModelType;
import dev.langchain4j.model.ModelProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The listers against a local HTTP server standing in for each provider's /models. */
class ModelListersTest {

    private HttpServer server;
    private final Map<String, String> answers = new ConcurrentHashMap<>();
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final List<Map<String, List<String>>> headers = new CopyOnWriteArrayList<>();
    private volatile int status = 200;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String target = exchange.getRequestURI().toString();
            requests.add(target);
            headers.add(Map.copyOf(exchange.getRequestHeaders()));
            byte[] body = answers.getOrDefault(target, "{}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1/";
    }

    private ProviderSettings settings() {
        return new ProviderSettings("secret-key-123", base(), Duration.ofSeconds(5), 0, null);
    }

    @Test
    void openRouterStyleListKeepsNameContextModalitiesAndTellsChatByOutputModalities() {
        answers.put("/api/v1/models", """
                {"data":[
                  {"id":"google/gemini-3-flash-preview","name":"Google: Gemini 3 Flash Preview","created":1765000000,
                   "context_length":1048576,"architecture":{"input_modalities":["text","image","file"],"output_modalities":["text"]},
                   "supported_parameters":["temperature","tools","tool_choice"],
                   "pricing":{"prompt":"0.0000003","completion":"0.0000025"}},
                  {"id":"google/gemini-3-pro-image","name":"Image","context_length":131072,
                   "architecture":{"output_modalities":["image","text"]},"supported_parameters":["temperature"],
                   "pricing":{"prompt":"-1","completion":"-1"}},
                  {"id":"x/music","architecture":{"output_modalities":["audio"]}},
                  {"id":"x/painter","architecture":{"input_modalities":["text"],"output_modalities":["image"]}}
                ]}""");

        List<DiscoveredModel> models = new OpenAiCompatibleProviderFactory().modelLister(settings()).listModels();

        assertThat(models).containsExactly(
                new DiscoveredModel("google/gemini-3-flash-preview", "Google: Gemini 3 Flash Preview", 1048576, 1765000000L, true,
                        List.of("text", "image", "file"), List.of("text"), true, new ModelPricing(0.3, 2.5)),
                new DiscoveredModel("google/gemini-3-pro-image", "Image", 131072, 0, true, null, List.of("image", "text"), false),
                new DiscoveredModel("x/music", null, null, 0, false, null, List.of("audio")),
                new DiscoveredModel("x/painter", null, null, 0, false, List.of("text"), List.of("image")));
        assertThat(requests).containsExactly("/api/v1/models");
        assertThat(headers.getFirst().get("Authorization")).containsExactly("Bearer secret-key-123");
    }

    @Test
    void openRouterBenchmarksGiveIntelligenceAndTheWeeklyTopGivesPopularity() {
        answers.put("/api/v1/models", """
                {"data":[
                  {"id":"a/smart","benchmarks":{"artificial_analysis":{"intelligence_index":65,"coding_index":null}}},
                  {"id":"b/unscored","benchmarks":{"artificial_analysis":{"intelligence_index":null}}},
                  {"id":"c/no-benchmarks"}
                ]}""");
        answers.put("/api/v1/models?sort=most-popular", """
                {"data":[{"id":"b/unscored"},{"id":"x/other"},{"id":"a/smart"}]}""");

        List<DiscoveredModel> models = new OpenAiCompatibleProviderFactory().modelLister(settings()).listModels();

        assertThat(models).extracting(DiscoveredModel::scores).containsExactly(
                new ModelScores(65, 3), new ModelScores(null, 1), null);
        assertThat(requests).containsExactly("/api/v1/models", "/api/v1/models?sort=most-popular");
        assertThat(headers.get(1).get("Authorization")).containsExactly("Bearer secret-key-123");
    }

    @Test
    void failedWeeklyTopLeavesPopularityOut() {
        answers.put("/api/v1/models", """
                {"data":[{"id":"a/smart","benchmarks":{"artificial_analysis":{"intelligence_index":65}}}]}""");

        assertThat(new OpenAiCompatibleProviderFactory().modelLister(settings()).listModels())
                .extracting(DiscoveredModel::scores).containsExactly(new ModelScores(65, null));
    }

    @Test
    void listWithoutBenchmarksIsAskedOnce() {
        answers.put("/api/v1/models", """
                {"data":[{"id":"gpt-5.4-mini"}]}""");

        new OpenAiCompatibleProviderFactory().modelLister(settings()).listModels();

        assertThat(requests).containsExactly("/api/v1/models");
    }

    @Test
    void openAiStyleListTellsChatByName() {
        answers.put("/api/v1/models", """
                {"object":"list","data":[
                  {"id":"gpt-5.4-mini","object":"model","created":1,"owned_by":"openai"},
                  {"id":"text-embedding-3-small","created":2},
                  {"id":"whisper-1"},{"id":"tts-1-hd"},{"id":"dall-e-3"},{"id":"omni-moderation-latest"},
                  {"id":"gpt-4o"},{"id":"o3-mini"},{"id":"grok-4"},{"id":"grok-3"},
                  {"id":"gpt-image-1"},{"id":"imagen-4"},{"id":"grok-2-image"}
                ]}""");

        List<DiscoveredModel> models = new OpenAiCompatibleProviderFactory().modelLister(settings()).listModels();

        assertThat(models).filteredOn(DiscoveredModel::chat).extracting(DiscoveredModel::name).containsExactly("gpt-5.4-mini", "gpt-4o", "o3-mini", "grok-4", "grok-3", "grok-2-image");
        assertThat(models).hasSize(13);
        assertThat(models).filteredOn(m -> m.outputModalities() != null).containsExactly(
                new DiscoveredModel("grok-2-image", null, null, 0, true, null, List.of("text", "image")));
        assertThat(models.getFirst()).isEqualTo(new DiscoveredModel("gpt-5.4-mini", null, null, 1, true, List.of("text", "image")));
        assertThat(models).filteredOn(m -> m.inputModalities() != null).extracting(DiscoveredModel::name)
                .containsExactly("gpt-5.4-mini", "gpt-4o", "grok-4");
    }

    @Test
    void openAiModelsThatTakeToolsOnlyInTheResponsesApiAreMarked() {
        List<DiscoveredModel> marked = OpenAiCompatibleModelLister.withoutTools(java.util.stream.Stream
                .of("gpt-6-astra", "gpt-6.3-astra", "gpt-6.1-sol", "gpt-6.2-sol", "gpt-6-sol", "gpt-6-luna", "gpt-5.4-mini")
                .map(name -> new DiscoveredModel(name, null, null, 0, true, null, null, null)).toList());

        assertThat(marked).filteredOn(m -> Boolean.FALSE.equals(m.supportsTools())).extracting(DiscoveredModel::name)
                .containsExactly("gpt-6-astra", "gpt-6.3-astra", "gpt-6.1-sol", "gpt-6.2-sol");
        assertThat(marked).filteredOn(m -> m.supportsTools() == null).hasSize(3);
    }

    @Test
    void anthropicFollowsEveryPage() {
        answers.put("/api/v1/models?limit=1000", """
                {"data":[{"id":"claude-a","display_name":"Claude A","created_at":"2026-01-02T00:00:00Z","max_input_tokens":200000}],
                 "has_more":true,"last_id":"claude-a"}""");
        answers.put("/api/v1/models?limit=1000&after_id=claude-a", """
                {"data":[{"id":"claude-b","display_name":"Claude B"}],"has_more":false,"last_id":"claude-b"}""");

        List<DiscoveredModel> models = new AnthropicProviderFactory().modelLister(settings()).listModels();

        assertThat(models).containsExactly(
                new DiscoveredModel("claude-a", "Claude A", 200000, Instant.parse("2026-01-02T00:00:00Z").getEpochSecond(), true,
                        List.of("text", "image")),
                new DiscoveredModel("claude-b", "Claude B", null, 0, true, List.of("text", "image")));
        assertThat(headers.getFirst().get("X-api-key")).containsExactly("secret-key-123");
        assertThat(headers.getFirst().get("Anthropic-version")).containsExactly(AnthropicModelLister.API_VERSION);
    }

    @Test
    void failuresCarryOnlyTheStatusNeverTheKeyOrBody() {
        status = 401;
        answers.put("/api/v1/models", "{\"error\":\"bad key secret-key-123\"}");

        assertThatThrownBy(() -> new OpenAiCompatibleProviderFactory().modelLister(settings()).listModels())
                .isInstanceOf(ModelListException.class)
                .hasMessage("HTTP 401");
    }

    @Test
    void answerWithoutDataListFails() {
        answers.put("/api/v1/models", "{\"models\":[]}");

        assertThatThrownBy(() -> new AnthropicProviderFactory().modelLister(settings()).listModels())
                .isInstanceOf(ModelListException.class);
    }

    @Test
    void unreachableProviderFailsWithTheErrorType() {
        server.stop(0);

        assertThatThrownBy(() -> new OpenAiCompatibleProviderFactory().modelLister(settings()).listModels())
                .isInstanceOf(ModelListException.class)
                .message().doesNotContain("secret-key-123");
    }

    @Test
    void geminiKeepsChatAndOtherTypesAndDropsEmbeddings() {
        GeminiModelLister lister = new GeminiModelLister(() -> List.of(
                ModelDescription.builder().provider(ModelProvider.GOOGLE_AI_GEMINI).name("gemini-3-flash").displayName("Gemini 3 Flash").maxInputTokens(1000)
                        .type(ModelType.CHAT).build(),
                ModelDescription.builder().provider(ModelProvider.GOOGLE_AI_GEMINI).name("text-embedding-004").type(ModelType.EMBEDDING).build(),
                ModelDescription.builder().provider(ModelProvider.GOOGLE_AI_GEMINI).name("aqa").build()));

        assertThat(lister.listModels()).containsExactly(
                new DiscoveredModel("gemini-3-flash", "Gemini 3 Flash", 1000, 0, true, List.of("text", "image")),
                new DiscoveredModel("text-embedding-004", null, null, 0, false),
                new DiscoveredModel("aqa", null, null, 0, true));
    }

    @Test
    void geminiDropsImagenAndMarksTheImageModels() {
        GeminiModelLister lister = new GeminiModelLister(() -> List.of(
                ModelDescription.builder().provider(ModelProvider.GOOGLE_AI_GEMINI).name("gemini-2.5-flash").type(ModelType.CHAT).build(),
                ModelDescription.builder().provider(ModelProvider.GOOGLE_AI_GEMINI).name("gemini-2.5-flash-image").type(ModelType.CHAT).build(),
                ModelDescription.builder().provider(ModelProvider.GOOGLE_AI_GEMINI).name("imagen-4").type(ModelType.CHAT).build()));

        assertThat(lister.listModels()).containsExactly(
                new DiscoveredModel("gemini-2.5-flash", null, null, 0, true, List.of("text", "image")),
                new DiscoveredModel("gemini-2.5-flash-image", null, null, 0, true, List.of("text", "image"), List.of("text", "image")),
                new DiscoveredModel("imagen-4", null, null, 0, false));
    }

    @Test
    void everyFactoryHasALister() {
        assertThat(new GeminiProviderFactory().modelLister(settings())).isInstanceOf(GeminiModelLister.class);
    }
}
