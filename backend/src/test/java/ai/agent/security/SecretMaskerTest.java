package ai.agent.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SecretMaskerTest {

    @AfterEach
    void forget() {
        SecretMasker.clear();
    }

    @Test
    void masksRegisteredKeys() {
        SecretMasker.register("sk-test-registered-123");

        assertThat(SecretMasker.mask("Incorrect API key provided: sk-test-registered-123. Check it."))
                .isEqualTo("Incorrect API key provided: ***. Check it.");
    }

    @Test
    void masksTheLongerKeyWholeWhenAnotherIsPartOfIt() {
        SecretMasker.register("shared-part");
        SecretMasker.register("sk-shared-part-and-more");

        assertThat(SecretMasker.mask("bad key sk-shared-part-and-more")).isEqualTo("bad key ***");
    }

    @Test
    void masksValuesAfterKeyAndBearerEvenWhenNotRegistered() {
        assertThat(SecretMasker.mask("GET https://proxy/v1?key=AIzaUnknown123&alt=sse failed"))
                .isEqualTo("GET https://proxy/v1?key=***&alt=sse failed");
        assertThat(SecretMasker.mask("header Authorization: Bearer abc.def-ghi rejected"))
                .isEqualTo("header Authorization: Bearer *** rejected");
    }

    @Test
    void keepsTheMessageWithoutKeys() {
        String message = "The model `gpt-x` does not exist or you do not have access to it.";

        assertThat(SecretMasker.mask(message)).isEqualTo(message);
        assertThat(SecretMasker.mask(null)).isEmpty();
    }

    @Test
    void ignoresBlankAndShortValues() {
        SecretMasker.register(null);
        SecretMasker.register("  ");
        SecretMasker.register("model");

        assertThat(SecretMasker.mask("model not found")).isEqualTo("model not found");
    }

    @Test
    void cutsLongMessages() {
        String masked = SecretMasker.mask("x".repeat(2000));

        assertThat(masked).hasSize(SecretMasker.MAX_LENGTH + 3).endsWith("...");
    }
}
