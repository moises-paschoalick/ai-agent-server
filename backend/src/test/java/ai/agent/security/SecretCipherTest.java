package ai.agent.security;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretCipherTest {

    @TempDir
    Path dir;

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String OTHER_KEY = Base64.getEncoder().encodeToString("another-key-another-key-another-".getBytes());

    private final SecretCipher cipher = new SecretCipher(KEY);

    @Test
    void roundTripWithADifferentValueEachTime() {
        String first = cipher.encrypt("chn_1", "123:segredo");
        String second = cipher.encrypt("chn_1", "123:segredo");

        assertThat(first).isNotEqualTo(second).doesNotContain("segredo");
        assertThat(cipher.decrypt("chn_1", first)).isEqualTo("123:segredo");
        assertThat(cipher.decrypt("chn_1", second)).isEqualTo("123:segredo");
    }

    @Test
    void anotherKeyOwnerOrValueIsUnreadable() {
        String encrypted = cipher.encrypt("chn_1", "123:segredo");

        assertThatThrownBy(() -> new SecretCipher(OTHER_KEY).decrypt("chn_1", encrypted))
                .isInstanceOf(SecretCipher.UnreadableSecretException.class).hasMessageContaining("AGENT_SECRETS_KEY");
        assertThatThrownBy(() -> cipher.decrypt("chn_2", encrypted)).isInstanceOf(SecretCipher.UnreadableSecretException.class);
        assertThatThrownBy(() -> cipher.decrypt("chn_1", "AAAA")).isInstanceOf(SecretCipher.UnreadableSecretException.class);
    }

    @Test
    void malformedKeyStopsTheStartup() {
        assertThatThrownBy(() -> new SecretCipher("not base64!")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("AGENT_SECRETS_KEY").hasMessageNotContaining("not base64!");
        assertThatThrownBy(() -> new SecretCipher(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("AGENT_SECRETS_KEY");
    }

    @Test
    void withoutAKeyTheServerStartsButReadsNothing() {
        assertThatCode(() -> new SecretCipher("")).doesNotThrowAnyException();
        SecretCipher none = new SecretCipher(" ");
        assertThatThrownBy(() -> none.decrypt("chn_1", cipher.encrypt("chn_1", "x")))
                .isInstanceOf(SecretCipher.UnreadableSecretException.class).hasMessageContaining("AGENT_SECRETS_KEY");
        assertThatThrownBy(() -> none.encrypt("chn_1", "x")).isInstanceOf(SecretCipher.KeyUnavailableException.class);
    }

    @Test
    void nothingIsWrittenAtStartupAndTheKeyIsGeneratedForTheFirstSecret() throws Exception {
        Path file = dir.resolve("secrets.key");
        SecretCipher generated = new SecretCipher("", dir.toString(), "memory");
        assertThat(file).doesNotExist();

        String encrypted = generated.encrypt("chn_1", "123:segredo");

        assertThat(file).exists();
        assertThat(Base64.getDecoder().decode(Files.readString(file))).hasSize(32);
        SecretCipher restarted = new SecretCipher("", dir.toString(), "memory");
        assertThat(restarted.decrypt("chn_1", encrypted)).isEqualTo("123:segredo");
    }

    @Test
    void theGeneratedKeyCanBeCopiedToTheVariable() throws Exception {
        String encrypted = new SecretCipher("", dir.toString(), "memory").encrypt("chn_1", "123:segredo");
        String content = Files.readString(dir.resolve("secrets.key"));
        Files.delete(dir.resolve("secrets.key"));

        SecretCipher fromVariable = new SecretCipher(content, dir.toString(), "memory");

        assertThat(fromVariable.decrypt("chn_1", encrypted)).isEqualTo("123:segredo");
        assertThat(dir.resolve("secrets.key")).doesNotExist();
    }

    @Test
    void theVariableWinsOverTheFile() throws Exception {
        new SecretCipher("", dir.toString(), "memory").encrypt("chn_1", "x");
        String fromFile = new SecretCipher("", dir.toString(), "memory").encrypt("chn_1", "123:segredo");

        assertThatThrownBy(() -> new SecretCipher(KEY, dir.toString(), "memory").decrypt("chn_1", fromFile))
                .isInstanceOf(SecretCipher.UnreadableSecretException.class);
    }

    @Test
    void aLostKeyIsNotReplacedAtStartup() {
        String encrypted = new SecretCipher("", dir.resolve("old").toString(), "memory").encrypt("chn_1", "x");

        SecretCipher lost = new SecretCipher("", dir.resolve("new").toString(), "memory");

        assertThatThrownBy(() -> lost.decrypt("chn_1", encrypted))
                .isInstanceOf(SecretCipher.UnreadableSecretException.class).hasMessageContaining("missing");
        assertThat(dir.resolve("new/secrets.key")).doesNotExist();
    }

    @Test
    void aTruncatedFileStopsTheStartupWithoutShowingNorReplacingIt() throws Exception {
        Path file = Files.writeString(dir.resolve("secrets.key"), "AAAAAAAAAAAAAAAA");

        assertThatThrownBy(() -> new SecretCipher("", dir.toString(), "memory"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining(file.toString())
                .hasMessageNotContaining("AAAAAAAAAAAAAAAA");
        assertThat(Files.readString(file)).isEqualTo("AAAAAAAAAAAAAAAA");
    }

    @Test
    void aFolderThatCannotBeWrittenMakesTheKeyUnavailable() throws Exception {
        Path notADirectory = Files.writeString(dir.resolve("file"), "x");
        SecretCipher cipher = new SecretCipher("", notADirectory.toString(), "memory");

        assertThatThrownBy(cipher::ensureKey).isInstanceOf(SecretCipher.KeyUnavailableException.class)
                .hasMessageContaining("AGENT_SECRETS_KEY");
    }

    @Test
    void theKeyValueNeverGoesToTheLog() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(SecretCipher.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            new SecretCipher("", dir.toString(), "postgres").ensureKey();
        } finally {
            logger.detachAppender(appender);
        }
        String key = Files.readString(dir.resolve("secrets.key"));

        assertThat(appender.list).isNotEmpty().allSatisfy(e -> assertThat(e.getFormattedMessage()).doesNotContain(key));
        assertThat(appender.list).anySatisfy(e -> assertThat(e.getFormattedMessage()).contains("AGENT_STORE=postgres", "AGENT_SECRETS_KEY"));
    }
}
