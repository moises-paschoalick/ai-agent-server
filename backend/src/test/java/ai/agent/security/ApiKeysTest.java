package ai.agent.security;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiKeysTest {

    @TempDir
    Path dir;

    @Test
    void acceptsAnyConfiguredKeyIgnoringSpacesAndEmptyEntries() {
        ApiKeys keys = new ApiKeys(" chave-a-0123456789abcdefghij , ,chave-b-0123456789abcdefghij ");

        assertThat(keys.isEmpty()).isFalse();
        assertThat(keys.matches("chave-a-0123456789abcdefghij")).isTrue();
        assertThat(keys.matches("chave-b-0123456789abcdefghij")).isTrue();
        assertThat(keys.matches("chave-c")).isFalse();
        assertThat(keys.matches("chave-a-0123456789abcdefghij ")).isFalse();
        assertThat(keys.matches(null)).isFalse();
    }

    @Test
    void emptyConfigurationRejectsEverything() {
        ApiKeys keys = new ApiKeys("");
        assertThat(keys.isEmpty()).isTrue();
        assertThat(keys.matches("qualquer")).isFalse();
        assertThat(new ApiKeys(null).isEmpty()).isTrue();
    }

    @Test
    void refusesShortClientKeyWithoutShowingIt() {
        assertThatThrownBy(() -> new ApiKeys("chave-a-0123456789abcdefghij,62ee1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AGENT_API_KEYS (key 2 of 2) has 5 characters")
                .hasMessageNotContaining("62ee1");
    }

    @Test
    void masksLongAndShortKeys() {
        assertThat(ApiKeys.mask("sk-local-abcdef-xyz")).isEqualTo("sk-lo***xyz");
        assertThat(ApiKeys.mask("abc123")).isEqualTo("***");
        assertThat(ApiKeys.mask("12345678")).isEqualTo("***");
        assertThat(ApiKeys.mask("123456789")).isEqualTo("12345***789");
        assertThat(ApiKeys.mask(null)).isEqualTo("***");
    }

    @Test
    void withGenerationOnThePlaygroundKeyIsGeneratedOnceAndKept() throws Exception {
        ApiKeys first = new ApiKeys("", true, "", "", "", dir.toString());
        Path file = dir.resolve("playground.key");
        String generated = Files.readString(file);

        assertThat(generated).hasSizeGreaterThanOrEqualTo(32).doesNotContainAnyWhitespaces();
        assertThat(first.isEmpty()).isFalse();
        assertThat(first.matches(generated)).isTrue();
        assertThat(first.matches("chave-a-0123456789abcdefghij")).isFalse();

        ApiKeys restarted = new ApiKeys("", true, "", "", "", dir.toString());
        assertThat(Files.readString(file)).isEqualTo(generated);
        assertThat(restarted.matches(generated)).isTrue();
    }

    @Test
    void theGeneratedKeyIsAcceptedOutsideTheList() throws Exception {
        ApiKeys keys = new ApiKeys("chave-a-0123456789abcdefghij", true, "", "", "", dir.toString());

        assertThat(keys.matches("chave-a-0123456789abcdefghij")).isTrue();
        assertThat(keys.matches(Files.readString(dir.resolve("playground.key")))).isTrue();
    }

    @Test
    void theKeyFileCanBeElsewhere() {
        Path file = dir.resolve("shared/playground.key");
        ApiKeys keys = new ApiKeys("", true, "", null, file.toString(), dir.resolve("data").toString());

        assertThat(file).exists();
        assertThat(dir.resolve("data/playground.key")).doesNotExist();
        assertThat(keys.isEmpty()).isFalse();
    }

    @Test
    void withGenerationOffNoFileIsCreatedAndOnlyTheListIsAccepted() {
        try (Logs logs = Logs.of(ApiKeys.class)) {
            ApiKeys keys = new ApiKeys("chave-a-0123456789abcdefghij", false, "", "", "", dir.toString());

            assertThat(dir.resolve("playground.key")).doesNotExist();
            assertThat(keys.matches("chave-a-0123456789abcdefghij")).isTrue();
            assertThat(logs.warnings()).isEmpty();
        }
    }

    @Test
    void withGenerationOffAnOldFileIsIgnoredWithAWarning() throws Exception {
        new ApiKeys("", true, "", "", "", dir.toString());
        String generated = Files.readString(dir.resolve("playground.key"));

        try (Logs logs = Logs.of(ApiKeys.class)) {
            ApiKeys keys = new ApiKeys("chave-a-0123456789abcdefghij", false, "", "", "", dir.toString());

            assertThat(keys.matches(generated)).isFalse();
            assertThat(dir.resolve("playground.key")).exists();
            assertThat(logs.warnings()).anySatisfy(w -> assertThat(w).contains("Ignored the playground key").contains("AGENT_PLAYGROUND_KEY_GENERATE"))
                    .noneSatisfy(w -> assertThat(w).contains(generated));
        }
    }

    @Test
    void theOldVariableIsIgnoredWithAWarningThatHidesItsValue() throws Exception {
        String old = "chave-b-0123456789abcdefghij";
        try (Logs logs = Logs.of(ApiKeys.class)) {
            ApiKeys keys = new ApiKeys("chave-a-0123456789abcdefghij", true, "", old, "", dir.toString());

            assertThat(keys.matches(old)).isFalse();
            assertThat(keys.matches(Files.readString(dir.resolve("playground.key")))).isTrue();
            assertThat(logs.warnings()).anySatisfy(w -> assertThat(w).contains("AGENT_API_KEY is no longer read").contains("AGENT_API_KEYS"))
                    .noneSatisfy(w -> assertThat(w).contains(old));
        }
        assertThat(new ApiKeys(old, true, "", old, "", dir.toString()).matches(old)).isTrue();
    }

    @Test
    void withNoKeyAtAllTheWarningNamesTheList() {
        try (Logs logs = Logs.of(ApiKeys.class)) {
            assertThat(new ApiKeys("", false, "", "", "", dir.toString()).isEmpty()).isTrue();
            assertThat(logs.warnings()).anySatisfy(w -> assertThat(w).contains("No API keys").contains("AGENT_API_KEYS")
                    .doesNotContain("AGENT_API_KEY "));
        }
    }

    @Test
    void aFileThatCannotBeWrittenLeavesNoKey() throws Exception {
        Path notADirectory = Files.writeString(dir.resolve("file"), "x");

        ApiKeys keys = new ApiKeys("", true, "", "", notADirectory.resolve("playground.key").toString(), dir.toString());

        assertThat(keys.isEmpty()).isTrue();
        assertThat(new ApiKeys("chave-a-0123456789abcdefghij", true, "", "", notADirectory.resolve("playground.key").toString(), dir.toString())
                .matches("chave-a-0123456789abcdefghij")).isTrue();
    }

    @Test
    void theMarkedKeyOfTheListIsThePlaygroundsWithoutAddingAKey() {
        String client = "chave-a-0123456789abcdefghij";
        String front = "chave-p-0123456789abcdefghij";
        ApiKeys keys = new ApiKeys(client + "," + front, false, front, "", "", dir.toString());

        assertThat(keys.matches(front)).isTrue();
        assertThat(keys.isPlayground(front)).isTrue();
        assertThat(keys.isPlaygroundCaller(ai.agent.audit.AuditContext.hash(front))).isTrue();
        assertThat(keys.isPlayground(client)).isFalse();
        assertThat(keys.isPlaygroundCaller(ai.agent.audit.AuditContext.hash(client))).isFalse();
    }

    @Test
    void aMarkOutsideTheListIsIgnoredWithAWarningThatHidesIt() throws Exception {
        String mark = "chave-p-0123456789abcdefghij";
        try (Logs logs = Logs.of(ApiKeys.class)) {
            ApiKeys keys = new ApiKeys("chave-a-0123456789abcdefghij", true, mark, "", "", dir.toString());
            String generated = Files.readString(dir.resolve("playground.key"));

            assertThat(keys.matches(mark)).isFalse();
            assertThat(keys.isPlayground(mark)).isFalse();
            assertThat(keys.matches(generated)).isTrue();
            assertThat(keys.isPlayground(generated)).isTrue();
            assertThat(logs.warnings()).anySatisfy(w -> assertThat(w).contains("AGENT_PLAYGROUND_KEY is not one of AGENT_API_KEYS"))
                    .noneSatisfy(w -> assertThat(w).contains(mark));
        }
    }

    /** Warnings logged by a class while open. */
    private static final class Logs implements AutoCloseable {
        private final Logger logger;
        private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

        private Logs(Class<?> type) {
            logger = (Logger) LoggerFactory.getLogger(type);
            appender.start();
            logger.addAppender(appender);
        }

        static Logs of(Class<?> type) {
            return new Logs(type);
        }

        List<String> warnings() {
            return appender.list.stream().filter(e -> e.getLevel() == Level.WARN).map(ILoggingEvent::getFormattedMessage).toList();
        }

        @Override
        public void close() {
            logger.detachAppender(appender);
        }
    }
}
