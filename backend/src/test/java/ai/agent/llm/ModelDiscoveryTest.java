package ai.agent.llm;

import ai.agent.configuration.AgentLlmProperties;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class ModelDiscoveryTest {

    private static final AgentLlmProperties.Discovery SETTINGS =
            new AgentLlmProperties.Discovery(true, Duration.ofHours(1), Duration.ofMinutes(1), Duration.ofMillis(300));

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final List<ModelDiscovery> created = new ArrayList<>();

    @AfterEach
    void close() {
        created.forEach(ModelDiscovery::close);
    }

    private ModelDiscovery discovery(Map<String, ModelLister> listers) {
        ModelDiscovery discovery = new ModelDiscovery(listers, SETTINGS, now::get);
        created.add(discovery);
        return discovery;
    }

    private static DiscoveredModel chat(String name) {
        return new DiscoveredModel(name, null, null, 0, true);
    }

    /** Lister that counts its calls and answers the given models. */
    private static final class Counting implements ModelLister {
        final AtomicInteger calls = new AtomicInteger();
        final List<DiscoveredModel> models;

        Counting(DiscoveredModel... models) {
            this.models = List.of(models);
        }

        @Override
        public List<DiscoveredModel> listModels() {
            calls.incrementAndGet();
            return models;
        }
    }

    @Test
    void keepsOnlyChatModels() {
        ModelDiscovery discovery = discovery(Map.of("openai", () -> List.of(
                chat("gpt-5.4-mini"), new DiscoveredModel("text-embedding-3-small", null, null, 0, false))));

        assertThat(discovery.models()).containsExactly(Map.entry("openai", List.of(chat("gpt-5.4-mini"))));
    }

    @Test
    void secondListingWithinTheTtlDoesNotAskAgain() {
        Counting lister = new Counting(chat("a"));
        ModelDiscovery discovery = discovery(Map.of("p", lister));

        discovery.models();
        now.addAndGet(Duration.ofMinutes(59).toMillis());
        assertThat(discovery.models().get("p")).containsExactly(chat("a"));
        assertThat(lister.calls).hasValue(1);
    }

    @Test
    void expiredCacheAsksAgain() {
        Counting lister = new Counting(chat("a"));
        ModelDiscovery discovery = discovery(Map.of("p", lister));

        discovery.models();
        now.addAndGet(Duration.ofHours(1).toMillis() + 1);
        discovery.models();
        assertThat(lister.calls).hasValue(2);
    }

    @Test
    void failingProviderIsEmptyAndDoesNotAffectTheOthers() {
        AtomicInteger failures = new AtomicInteger();
        ModelDiscovery discovery = discovery(Map.of(
                "openrouter", () -> {
                    failures.incrementAndGet();
                    throw new ModelListException("HTTP 500");
                },
                "openai", new Counting(chat("gpt-5.4"))));

        Map<String, List<DiscoveredModel>> models = discovery.models();

        assertThat(models.get("openrouter")).isEmpty();
        assertThat(models.get("openai")).containsExactly(chat("gpt-5.4"));

        // the failure is cached for the shorter failure TTL, then retried
        now.addAndGet(Duration.ofSeconds(30).toMillis());
        discovery.models();
        assertThat(failures).hasValue(1);
        now.addAndGet(Duration.ofSeconds(31).toMillis());
        discovery.models();
        assertThat(failures).hasValue(2);
    }

    @Test
    void slowProviderDoesNotHoldTheListingAndFillsTheCacheLater() throws InterruptedException {
        CountDownLatch release = new CountDownLatch(1);
        ModelDiscovery discovery = discovery(Map.of(
                "slow", () -> {
                    try {
                        release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return List.of(chat("late"));
                },
                "fast", new Counting(chat("quick"))));

        long start = System.nanoTime();
        Map<String, List<DiscoveredModel>> first = discovery.models();
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        assertThat(elapsedMs).isLessThan(2_000);
        assertThat(first.get("slow")).isEmpty();
        assertThat(first.get("fast")).containsExactly(chat("quick"));

        release.countDown();
        for (int i = 0; i < 50 && discovery.models().get("slow").isEmpty(); i++) {
            Thread.sleep(20);
        }
        assertThat(discovery.models().get("slow")).containsExactly(chat("late"));
    }

    @Test
    void concurrentListingsShareOneQueryPerProvider() throws InterruptedException {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        ModelDiscovery discovery = discovery(Map.of("p", () -> {
            calls.incrementAndGet();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return List.of(chat("a"));
        }));

        Thread first = Thread.ofVirtual().start(discovery::models);
        Thread second = Thread.ofVirtual().start(discovery::models);
        Thread.sleep(100);
        release.countDown();
        first.join();
        second.join();

        assertThat(calls).hasValue(1);
    }

    @Test
    void noListersNoModels() {
        assertThat(discovery(Map.of()).models()).isEmpty();
    }

    @Test
    void failureLogNamesTheProviderButNeverTheKey() {
        Logger logger = (Logger) LoggerFactory.getLogger(ModelDiscovery.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            discovery(Map.of(
                    "gemini", () -> {
                        throw new IllegalStateException("GET https://x/models?key=secret-key-123 failed");
                    },
                    "openai", () -> {
                        throw new ModelListException("HTTP 401");
                    })).models();
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list).extracting(ILoggingEvent::getFormattedMessage)
                .containsExactlyInAnyOrder(
                        "Model discovery of provider 'gemini' failed: IllegalStateException",
                        "Model discovery of provider 'openai' failed: HTTP 401")
                .noneMatch(m -> m.contains("secret-key-123"));
    }
}
