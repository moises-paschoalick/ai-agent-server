package ai.agent.llm.keys;

import ai.agent.configuration.AgentLlmProperties;
import ai.agent.errors.ApiException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.security.SecretCipher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LlmSettingsTest {

    static final String OPENAI_KEY = "sk-proj-0123456789abcdefghijWXYZ";
    static final String ANTHROPIC_KEY = "sk-ant-api03-0123456789abcdefgh";
    static final String SECRETS_KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @TempDir
    Path dir;

    private static AgentLlmProperties.Provider provider(String key) {
        return new AgentLlmProperties.Provider("openai-compatible", key, null, null, null, null, null, null);
    }

    /** As application.properties: "openai:" = the recommended model of the first provider with a key. */
    private static AgentLlmProperties properties(String defaultModel, String openaiKey, String anthropicKey) {
        Map<String, AgentLlmProperties.Provider> providers = new LinkedHashMap<>();
        providers.put("openai", provider(openaiKey));
        providers.put("anthropic", provider(anthropicKey));
        providers.put("openrouter", provider(""));
        return new AgentLlmProperties(defaultModel, 0.3, Duration.ofSeconds(60), 2, 4096, providers, Map.of(), null);
    }

    private LlmSettings settings(AgentLlmProperties properties) {
        return new LlmSettings(properties, new InMemoryProviderKeyStore(dir.toString(), Clock.systemUTC()),
                new SecretCipher(SECRETS_KEY), Clock.systemUTC());
    }

    @Test
    void withoutKeysThereIsNoDefault() {
        LlmSettings settings = settings(properties("openai:", "", ""));
        assertThat(settings.current().defaultModel()).isEmpty();
        assertThat(settings.keys()).extracting(LlmSettings.KeyStatus::source).containsOnly(LlmSettings.Source.NONE);
    }

    @Test
    void aSavedKeyIsUsedRightAwayAndTheDefaultFollowsIt() {
        LlmSettings settings = settings(properties("openai:", "", ""));
        AtomicInteger changes = new AtomicInteger();
        settings.onChange(changes::incrementAndGet);

        LlmSettings.KeyStatus status = settings.save("anthropic", "  " + ANTHROPIC_KEY + " ");
        assertThat(status.source()).isEqualTo(LlmSettings.Source.STORED);
        assertThat(status.masked()).isEqualTo("sk-ant-…efgh");
        assertThat(settings.current().providers().get("anthropic").apiKey()).isEqualTo(ANTHROPIC_KEY);
        assertThat(settings.current().defaultModel()).startsWith("anthropic:");
        assertThat(changes).hasValue(1);

        // openai comes first in the order of the recommended default
        settings.save("openai", OPENAI_KEY);
        assertThat(settings.current().defaultModel()).startsWith("openai:");

        settings.remove("openai");
        assertThat(settings.current().providers().get("openai").active()).isFalse();
        assertThat(settings.current().defaultModel()).startsWith("anthropic:");
    }

    @Test
    void theKeyIsEncryptedAtRestAndReadAfterARestart() throws Exception {
        settings(properties("openai:", "", "")).save("openai", OPENAI_KEY);

        String file = Files.readString(dir.resolve(InMemoryProviderKeyStore.FILE_NAME));
        assertThat(file).contains("openai").doesNotContain(OPENAI_KEY).doesNotContain("0123456789abcdef");

        LlmSettings restarted = settings(properties("openai:", "", ""));
        assertThat(restarted.current().providers().get("openai").apiKey()).isEqualTo(OPENAI_KEY);
    }

    @Test
    void aKeyCannotBeReadWithAnotherSecretsKeyNorMovedToAnotherProvider() throws Exception {
        settings(properties("openai:", "", "")).save("openai", OPENAI_KEY);
        byte[] other = new byte[32];
        other[0] = 1;
        LlmSettings wrongKey = new LlmSettings(properties("openai:", "", ""),
                new InMemoryProviderKeyStore(dir.toString(), Clock.systemUTC()),
                new SecretCipher(Base64.getEncoder().encodeToString(other)), Clock.systemUTC());
        assertThat(wrongKey.current().providers().get("openai").active()).isFalse();

        Path file = dir.resolve(InMemoryProviderKeyStore.FILE_NAME);
        Files.writeString(file, Files.readString(file).replace("\"openai\"", "\"anthropic\""));
        LlmSettings moved = settings(properties("openai:", "", ""));
        assertThat(moved.current().providers().get("anthropic").active()).isFalse();
    }

    @Test
    void anEnvironmentKeyWinsAndCannotBeChanged() {
        LlmSettings settings = settings(properties("openai:", OPENAI_KEY, ""));
        LlmSettings.KeyStatus openai = settings.key("openai");
        assertThat(openai.source()).isEqualTo(LlmSettings.Source.ENV);
        assertThat(openai.masked()).isEqualTo("sk-proj…WXYZ");
        assertThatThrownBy(() -> settings.save("openai", ANTHROPIC_KEY)).isInstanceOf(ApiException.class)
                .hasMessageContaining("environment variable");
        assertThatThrownBy(() -> settings.remove("openai")).isInstanceOf(ApiException.class);
    }

    @Test
    void anExplicitDefaultStays() {
        LlmSettings settings = settings(properties("anthropic:claude-x", "", ""));
        settings.save("openai", OPENAI_KEY);
        assertThat(settings.current().defaultModel()).isEqualTo("anthropic:claude-x");
    }

    @Test
    void refusesBadKeysAndUnknownProviders() {
        LlmSettings settings = settings(properties("openai:", "", ""));
        assertThatThrownBy(() -> settings.save("openai", "short")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> settings.save("openai", "sk-proj 0123456789 abcdefghij")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> settings.save("openai", null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> settings.save("nope", OPENAI_KEY)).isInstanceOf(NotFoundException.class);
        assertThat(settings.keys()).extracting(LlmSettings.KeyStatus::source).containsOnly(LlmSettings.Source.NONE);
    }

    @Test
    void masksOnlyTheEnds() {
        assertThat(LlmSettings.mask(OPENAI_KEY)).isEqualTo("sk-proj…WXYZ");
        assertThat(LlmSettings.mask("short")).isEqualTo("***");
    }
}
