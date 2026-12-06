package ai.agent.security;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretCipherTest {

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
        assertThat(none.available()).isFalse();
        assertThatThrownBy(() -> none.decrypt("chn_1", cipher.encrypt("chn_1", "x")))
                .isInstanceOf(SecretCipher.UnreadableSecretException.class).hasMessageContaining("AGENT_SECRETS_KEY");
    }
}
