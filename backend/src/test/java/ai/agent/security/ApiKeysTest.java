package ai.agent.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeysTest {

    @TempDir
    Path dir;

    @Test
    void acceptsAnyConfiguredKeyIgnoringSpacesAndEmptyEntries() {
        ApiKeys keys = new ApiKeys(" chave-a , ,chave-b ");

        assertThat(keys.isEmpty()).isFalse();
        assertThat(keys.matches("chave-a")).isTrue();
        assertThat(keys.matches("chave-b")).isTrue();
        assertThat(keys.matches("chave-c")).isFalse();
        assertThat(keys.matches("chave-a ")).isFalse();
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
    void masksLongAndShortKeys() {
        assertThat(ApiKeys.mask("sk-local-abcdef-xyz")).isEqualTo("sk-lo***xyz");
        assertThat(ApiKeys.mask("abc123")).isEqualTo("***");
        assertThat(ApiKeys.mask("12345678")).isEqualTo("***");
        assertThat(ApiKeys.mask("123456789")).isEqualTo("12345***789");
        assertThat(ApiKeys.mask(null)).isEqualTo("***");
    }

    @Test
    void playgroundKeyFromTheVariableIsAcceptedWithoutBeingInTheList() {
        ApiKeys keys = new ApiKeys("chave-a", "chave-b", "", dir.toString());

        assertThat(keys.matches("chave-a")).isTrue();
        assertThat(keys.matches("chave-b")).isTrue();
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
        assertThat(first.matches("chave-a")).isFalse();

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

        ApiKeys keys = new ApiKeys("", "chave-b", "", dir.toString());

        assertThat(keys.matches("chave-b")).isTrue();
        assertThat(keys.matches(generated)).isFalse();
    }

    @Test
    void aFileThatCannotBeWrittenLeavesNoKey() throws Exception {
        Path notADirectory = Files.writeString(dir.resolve("file"), "x");

        ApiKeys keys = new ApiKeys("", "", notADirectory.resolve("playground.key").toString(), dir.toString());

        assertThat(keys.isEmpty()).isTrue();
        assertThat(new ApiKeys("chave-a", "", notADirectory.resolve("playground.key").toString(), dir.toString()).matches("chave-a")).isTrue();
    }
}
