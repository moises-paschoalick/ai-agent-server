package ai.agent.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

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
    void refusesShortPlaygroundKeyFromVariable() {
        assertThatThrownBy(() -> new ApiKeys("", "short-key", "", dir.toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AGENT_API_KEY has 9 characters");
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
    void playgroundKeyFromTheVariableIsAcceptedWithoutBeingInTheList() {
        ApiKeys keys = new ApiKeys("chave-a-0123456789abcdefghij", "chave-b-0123456789abcdefghij", "", dir.toString());

        assertThat(keys.matches("chave-a-0123456789abcdefghij")).isTrue();
        assertThat(keys.matches("chave-b-0123456789abcdefghij")).isTrue();
        assertThat(dir.resolve("playground.key")).doesNotExist();
    }

    @Test
    void withoutTheVariableThePlaygroundKeyIsGeneratedOnceAndKept() throws Exception {
        ApiKeys first = new ApiKeys("", "", "", dir.toString());
        Path file = dir.resolve("playground.key");
        String generated = Files.readString(file);

        assertThat(generated).hasSizeGreaterThanOrEqualTo(32).doesNotContainAnyWhitespaces();
        assertThat(first.isEmpty()).isFalse();
        assertThat(first.matches(generated)).isTrue();
        assertThat(first.matches("chave-a-0123456789abcdefghij")).isFalse();

        ApiKeys restarted = new ApiKeys("", "", "", dir.toString());
        assertThat(Files.readString(file)).isEqualTo(generated);
        assertThat(restarted.matches(generated)).isTrue();
    }

    @Test
    void theKeyFileCanBeElsewhere() {
        Path file = dir.resolve("shared/playground.key");
        ApiKeys keys = new ApiKeys("", null, file.toString(), dir.resolve("data").toString());

        assertThat(file).exists();
        assertThat(dir.resolve("data/playground.key")).doesNotExist();
        assertThat(keys.isEmpty()).isFalse();
    }

    @Test
    void theVariableWinsOverAnExistingFile() throws Exception {
        new ApiKeys("", "", "", dir.toString());
        String generated = Files.readString(dir.resolve("playground.key"));

        ApiKeys keys = new ApiKeys("", "chave-b-0123456789abcdefghij", "", dir.toString());

        assertThat(keys.matches("chave-b-0123456789abcdefghij")).isTrue();
        assertThat(keys.matches(generated)).isFalse();
    }

    @Test
    void aFileThatCannotBeWrittenLeavesNoKey() throws Exception {
        Path notADirectory = Files.writeString(dir.resolve("file"), "x");

        ApiKeys keys = new ApiKeys("", "", notADirectory.resolve("playground.key").toString(), dir.toString());

        assertThat(keys.isEmpty()).isTrue();
        assertThat(new ApiKeys("chave-a-0123456789abcdefghij", "", notADirectory.resolve("playground.key").toString(), dir.toString()).matches("chave-a-0123456789abcdefghij")).isTrue();
    }
}
