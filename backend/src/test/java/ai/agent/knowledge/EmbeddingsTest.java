package ai.agent.knowledge;

import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditQuery;
import ai.agent.audit.CostQuery;
import ai.agent.audit.InMemoryAuditLog;
import ai.agent.configuration.AgentLlmProperties;
import ai.agent.errors.ValidationException;
import ai.agent.knowledge.Embeddings.Operation;
import ai.agent.knowledge.Embeddings.Scope;
import ai.agent.llm.EmbeddingModels;
import ai.agent.llm.ProviderRegistry;
import ai.agent.llm.provider.AnthropicProviderFactory;
import ai.agent.llm.provider.GeminiProviderFactory;
import ai.agent.llm.provider.OpenAiCompatibleProviderFactory;
import ai.agent.support.FakeModelServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmbeddingsTest {

    private static final String SMALL = "openai:text-embedding-3-small";
    private static final Scope SCOPE = new Scope("thread_1", "run_1", "asst_1");

    private final FakeModelServer server = new FakeModelServer();
    private final InMemoryAuditLog audit = new InMemoryAuditLog();

    @AfterEach
    void close() {
        server.close();
    }

    @Test
    void sendsBatchesAndKeepsTheOrder() {
        openAi(64, 1000).openAi(6, 100);
        List<String> texts = IntStream.range(0, 70).mapToObj(i -> "text " + i).toList();

        List<float[]> vectors = embeddings("", "openai").embed(SMALL, texts, Operation.INDEX, Scope.NONE);

        assertThat(vectors).hasSize(70);
        assertThat(vectors.get(63)[0]).isEqualTo(63f);
        assertThat(vectors.get(64)[0]).isEqualTo(0f);
        assertThat(server.bodies()).hasSize(2);
        assertThat(server.bodies().get(0)).contains("\"text 63\"").doesNotContain("\"text 64\"");
    }

    @Test
    void recordsTokensAndCostButNeverTheText() {
        openAi(1, 10_000);

        embeddings("", "openai").embed(SMALL, List.of("salario da Ana"), Operation.SEARCH, SCOPE);

        AuditEvent event = events().getFirst();
        assertThat(event.type()).isEqualTo("embedding_call");
        assertThat(event.model()).isEqualTo(SMALL);
        assertThat(event.threadId()).isEqualTo("thread_1");
        assertThat(event.runId()).isEqualTo("run_1");
        assertThat(event.promptTokens()).isEqualTo(10_000);
        assertThat(event.costUsd()).isEqualByComparingTo("0.0002");
        assertThat(event.detail()).containsOnly(Map.entry("operation", "search"));
        assertThat(event.toString()).doesNotContain("da Ana");
        assertThat(audit.costs(new CostQuery(null, null, "thread_1")).total().costUsd()).isEqualByComparingTo("0.0002");
    }

    @Test
    void aModelOutOfTheListHasNoPrice() {
        openAi(1, 10);

        embeddings("", "openai").embed("openai:other", List.of("a"), Operation.INDEX, Scope.NONE);

        assertThat(events().getFirst().costUsd()).isNull();
        assertThat(audit.costs(new CostQuery(null, null, null)).total().unpricedCalls()).isEqualTo(1);
    }

    @Test
    void geminiGetsTheKindOfText() {
        String answer = "{\"embeddings\":[{\"values\":[1.0,2.0]}]}";
        server.reply(json(answer)).reply(json(answer));
        Embeddings embeddings = embeddings("", "gemini");

        assertThat(embeddings.embed("gemini:gemini-embedding-001", List.of("a"), Operation.SEARCH, Scope.NONE).getFirst()).hasSize(2);
        embeddings.embed("gemini:gemini-embedding-001", List.of("a"), Operation.INDEX, Scope.NONE);

        assertThat(server.bodies().get(0)).contains("RETRIEVAL_QUERY");
        assertThat(server.bodies().get(1)).contains("RETRIEVAL_DOCUMENT");
    }

    @Test
    void failuresHaveACodeAndASafeMessage() {
        server.status(401).status(429).silence();
        Embeddings embeddings = embeddings("", "openai");

        assertFailure(embeddings, "server_error", "refused the API key");
        assertFailure(embeddings, "rate_limit_exceeded", "rate limit");
        assertFailure(embeddings, "timeout", "took too long");
        assertThat(events()).hasSize(3).allSatisfy(e -> assertThat(e.outcome()).isEqualTo("error"));
        assertThat(audit.costs(new CostQuery(null, null, null)).total().calls()).isZero();
    }

    @Test
    void checkGivesTheDimensionsOrA400() {
        openAi(1, 1);
        server.status(401);
        Embeddings embeddings = embeddings("", "openai", "anthropic");

        assertThat(embeddings.check(SMALL)).isEqualTo(3);
        assertInvalid(() -> embeddings.check(SMALL), "refused the API key");
        assertInvalid(() -> embeddings.check("anthropic:claude-sonnet-5-6"), "has no embeddings");
        assertInvalid(() -> embeddings.check("gemini:gemini-embedding-001"), "is not configured");
        assertInvalid(() -> embeddings.check("text-embedding-3-small"), "provider:model");
        assertThat(server.bodies()).hasSize(2);
    }

    @Test
    void theDefaultFollowsTheConfigurationAndThenTheProvidersWithAKey() {
        assertThat(embeddings("gemini:gemini-embedding-2", "openai").defaultModel()).isEqualTo("gemini:gemini-embedding-2");
        assertThat(embeddings("", "gemini", "openai").defaultModel()).isEqualTo(SMALL);
        assertThat(embeddings("", "gemini").defaultModel()).isEqualTo("gemini:gemini-embedding-001");
        Embeddings none = embeddings("", "anthropic");
        assertThat(none.defaultModel()).isNull();
        assertThat(none.suggested()).isEmpty();
        assertInvalid(() -> none.modelOrDefault(null), "AGENT_EMBEDDING_MODEL");
        assertThat(none.modelOrDefault(" openai:x ")).isEqualTo("openai:x");
    }

    private void assertFailure(Embeddings embeddings, String code, String message) {
        assertThatThrownBy(() -> embeddings.embed(SMALL, List.of("a"), Operation.INDEX, Scope.NONE))
                .isInstanceOfSatisfying(EmbeddingException.class, e -> assertThat(e.getCode()).isEqualTo(code))
                .hasMessageContaining(message);
    }

    private static void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String message) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ValidationException.class,
                e -> assertThat(e.getParam()).isEqualTo("embedding_model")).hasMessageContaining(message);
    }

    private List<AuditEvent> events() {
        return audit.query(new AuditQuery(null, null, null, null, null, 100));
    }

    private Embeddings embeddings(String configured, String... active) {
        Map<String, String> types = Map.of("openai", OpenAiCompatibleProviderFactory.TYPE, "gemini", GeminiProviderFactory.TYPE,
                "anthropic", AnthropicProviderFactory.TYPE);
        Map<String, AgentLlmProperties.Provider> providers = types.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                e -> new AgentLlmProperties.Provider(e.getValue(), List.of(active).contains(e.getKey()) ? "key" : "",
                        server.url(), Duration.ofSeconds(1), 0, null, null, null)));
        AgentLlmProperties properties = new AgentLlmProperties(active[0] + ":m", 0.3, Duration.ofSeconds(1), 0, 4096,
                providers, Collections.emptyMap(), null);
        return new Embeddings(new ProviderRegistry(properties, List.of(new OpenAiCompatibleProviderFactory(),
                new GeminiProviderFactory(), new AnthropicProviderFactory())), new EmbeddingModels(), audit, configured);
    }

    private EmbeddingsTest openAi(int texts, int tokens) {
        String data = IntStream.range(0, texts).mapToObj(i -> "{\"object\":\"embedding\",\"index\":" + i + ",\"embedding\":[" + i + ",1,1]}")
                .collect(Collectors.joining(","));
        server.reply(json("{\"object\":\"list\",\"model\":\"m\",\"data\":[" + data + "],\"usage\":{\"prompt_tokens\":" + tokens
                + ",\"total_tokens\":" + tokens + "}}"));
        return this;
    }

    private static FakeModelServer.Reply json(String text) {
        return exchange -> {
            byte[] body = text.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        };
    }
}
