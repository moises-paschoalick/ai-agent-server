package com.agentcore.common;

import com.agentcore.errors.ValidationException;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MetadataRulesTest {

    @Test
    void acceptsWithinLimits() {
        assertThat(MetadataRules.validated(null)).isEmpty();
        assertThat(MetadataRules.validated(Map.of("user", "u-1"))).containsEntry("user", "u-1");
    }

    @Test
    void rejectsAboveLimits() {
        Map<String, String> tooMany = new HashMap<>();
        for (int i = 0; i < 17; i++) {
            tooMany.put("k" + i, "v");
        }
        assertThatThrownBy(() -> MetadataRules.validated(tooMany))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.getParam()).isEqualTo("metadata"));
        assertThatThrownBy(() -> MetadataRules.validated(Map.of("k".repeat(65), "v"))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> MetadataRules.validated(Map.of("k", "v".repeat(513)))).isInstanceOf(ValidationException.class);
    }
}
