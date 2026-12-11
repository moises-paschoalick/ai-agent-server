package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class OpenRouterReferenceTest {

    private static final AgentLlmProperties.Discovery SETTINGS =
            new AgentLlmProperties.Discovery(true, Duration.ofHours(1), Duration.ofMinutes(1), Duration.ofMillis(300));

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final List<ModelDiscovery> created = new ArrayList<>();

    @AfterEach
    void close() {
        created.forEach(ModelDiscovery::close);
    }

    private static DiscoveredModel chat(String name) {
        return new DiscoveredModel(name, null, null, 0, true);
    }

    private static DiscoveredModel ranked(String name, int intelligence, int popularity, double input, double output) {
        return new DiscoveredModel(name, null, null, 0, true, null, null, null, new ModelPricing(input, output),
                new ModelScores(intelligence, popularity));
    }

    private ModelDiscovery discovery(Map<String, ModelLister> listers, OpenRouterReference reference) {
        ModelDiscovery discovery = new ModelDiscovery(listers, SETTINGS, now::get, reference);
        created.add(discovery);
        return discovery;
    }

    @Test
    void directModelsGetTheScoresAndPriceOfTheSameModelOnOpenRouter() {
        AtomicInteger queries = new AtomicInteger();
        OpenRouterReference reference = new OpenRouterReference(true, () -> {
            queries.incrementAndGet();
            return List.of(ranked("openai/gpt-5.4-mini", 48, 7, 0.25, 2), ranked("google/gemini-3-flash", 60, 2, 0.5, 3));
        }, SETTINGS, now::get);
        ModelDiscovery discovery = discovery(Map.of(
                "openai", () -> List.of(chat("gpt-5.4-mini"), chat("gpt-unknown")),
                "gemini", () -> List.of(chat("gemini-3-flash"))), reference);

        Map<String, List<DiscoveredModel>> models = discovery.models();
        discovery.models();

        assertThat(models.get("openai")).containsExactly(
                chat("gpt-5.4-mini").withScores(new ModelScores(48, 7)).withPricing(new ModelPricing(0.25, 2)),
                chat("gpt-unknown"));
        assertThat(models.get("gemini").getFirst().scores()).isEqualTo(new ModelScores(60, 2));
        assertThat(queries).hasValue(1);
    }

    @Test
    void anActiveOpenRouterListStandsInForThePublicOne() {
        AtomicInteger queries = new AtomicInteger();
        OpenRouterReference reference = new OpenRouterReference(true, () -> {
            queries.incrementAndGet();
            return List.of();
        }, SETTINGS, now::get);

        Map<String, List<DiscoveredModel>> models = discovery(Map.of(
                "openai", () -> List.of(chat("gpt-5.4-mini")),
                "openrouter", () -> List.of(ranked("openai/gpt-5.4-mini", 48, 7, 0.25, 2))), reference).models();

        assertThat(models.get("openai").getFirst().scores()).isEqualTo(new ModelScores(48, 7));
        assertThat(queries).hasValue(0);
    }

    @Test
    void offOrFailedLeavesTheModelsAsTheyAre() {
        OpenRouterReference failing = new OpenRouterReference(true, () -> {
            throw new IllegalStateException("down");
        }, SETTINGS, now::get);

        assertThat(discovery(Map.of("openai", () -> List.of(chat("gpt-5.4-mini"))), failing).models().get("openai"))
                .containsExactly(chat("gpt-5.4-mini"));
        assertThat(discovery(Map.of("openai", () -> List.of(chat("gpt-5.4-mini"))), OpenRouterReference.off())
                .models().get("openai")).containsExactly(chat("gpt-5.4-mini"));
    }

    @Test
    void ownPriceAndScoresWin() {
        DiscoveredModel own = ranked("gpt-5.4-mini", 10, 1, 9, 9);

        assertThat(OpenRouterReference.complete("openai", own,
                Map.of("openai/gpt-5.4-mini", ranked("openai/gpt-5.4-mini", 48, 7, 0.25, 2)))).isEqualTo(own);
        assertThat(OpenRouterReference.complete("stub", chat("gpt-5.4-mini"),
                Map.of("openai/gpt-5.4-mini", ranked("openai/gpt-5.4-mini", 48, 7, 0.25, 2)))).isEqualTo(chat("gpt-5.4-mini"));
    }

    @Test
    void anthropicIdsMatchOpenRouterDottedNames() {
        assertThat(OpenRouterReference.openRouterName("claude-opus-4-5-20251101")).isEqualTo("claude-opus-4.5");
        assertThat(OpenRouterReference.openRouterName("claude-fable-5-1")).isEqualTo("claude-fable-5.1");
        assertThat(OpenRouterReference.openRouterName("claude-opus-5")).isEqualTo("claude-opus-5");
        assertThat(OpenRouterReference.openRouterName("gpt-5.4-mini")).isEqualTo("gpt-5.4-mini");
        assertThat(OpenRouterReference.complete("anthropic", chat("claude-haiku-4-5-20251001"),
                Map.of("anthropic/claude-haiku-4.5", ranked("anthropic/claude-haiku-4.5", 30, 9, 1, 5))).scores())
                .isEqualTo(new ModelScores(30, 9));
    }

    @Test
    void cachedCompleteUsesOnlyWhatWasAlreadyRead() {
        AtomicInteger queries = new AtomicInteger();
        OpenRouterReference reference = new OpenRouterReference(true, () -> {
            queries.incrementAndGet();
            return List.of(ranked("anthropic/claude-haiku-4.5", 30, 9, 1, 5));
        }, SETTINGS, now::get);
        ModelDiscovery discovery = discovery(Map.of("anthropic", () -> List.of(chat("claude-haiku-4-5-20251001"))), reference);

        assertThat(discovery.cachedComplete("anthropic", "claude-haiku-4-5-20251001")).isNull(); // cold cache
        assertThat(queries).hasValue(0);

        discovery.models();

        assertThat(discovery.cachedComplete("anthropic", "claude-haiku-4-5-20251001").pricing())
                .isEqualTo(new ModelPricing(1, 5));
        assertThat(discovery.cachedComplete("anthropic", "claude-haiku-4-5").pricing()) // declared, not discovered
                .isEqualTo(new ModelPricing(1, 5));
        assertThat(discovery.cachedComplete("anthropic", "claude-nothing")).isNull();
        assertThat(queries).hasValue(1);
    }

    @Test
    void providersWithoutAPrefixNeverQueryOpenRouter() {
        AtomicInteger queries = new AtomicInteger();
        OpenRouterReference reference = new OpenRouterReference(true, () -> {
            queries.incrementAndGet();
            return List.of();
        }, SETTINGS, now::get);

        discovery(Map.of("stub", () -> List.of(chat("x"))), reference).models();

        assertThat(queries).hasValue(0);
    }
}
