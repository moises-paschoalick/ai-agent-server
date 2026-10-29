package com.agentcore.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeysTest {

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
}
