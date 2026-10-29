package com.agentcore.services;

import com.agentcore.errors.ValidationException;
import com.agentcore.llm.ModelRouter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ChatSettingsTest {

    @Autowired
    private ModelRouter router;

    private ChatSettings settings;

    @BeforeEach
    void setUp() {
        settings = new ChatSettings(router, "Seja breve.", "stub:stub-model");
    }

    @Test
    void startsFromTheProperties() {
        assertThat(settings.systemPrompt()).isEqualTo("Seja breve.");
        assertThat(settings.model()).isEqualTo("stub:stub-model");
    }

    @Test
    void systemPromptRules() {
        settings.setSystemPrompt("Responda como um pirata.");
        assertThat(settings.systemPrompt()).isEqualTo("Responda como um pirata.");

        settings.setSystemPrompt("");
        assertThat(settings.systemPrompt()).isEmpty();

        assertThatThrownBy(() -> settings.setSystemPrompt(null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> settings.setSystemPrompt("x".repeat(20_001))).isInstanceOf(ValidationException.class);
        settings.setSystemPrompt("x".repeat(20_000));
    }

    @Test
    void modelIsValidatedAndBlankGoesBackToTheDefault() {
        settings.setModel("stub:outro");
        assertThat(settings.model()).isEqualTo("stub:outro");

        assertThatThrownBy(() -> settings.setModel("offline:x"))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Provider 'offline' is not configured.");
        assertThat(settings.model()).isEqualTo("stub:outro");

        settings.setModel("  ");
        assertThat(settings.model()).isEqualTo("stub:stub-model");
    }
}
