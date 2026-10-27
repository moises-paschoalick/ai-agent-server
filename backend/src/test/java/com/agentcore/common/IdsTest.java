package com.agentcore.common;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class IdsTest {

    @Test
    void idHasPrefixAnd24Alphanumerics() {
        assertThat(Ids.newId("thread_")).matches("^thread_[A-Za-z0-9]{24}$");
        assertThat(Ids.newId("run_")).matches("^run_[A-Za-z0-9]{24}$");
    }

    @Test
    void idsDoNotRepeat() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            ids.add(Ids.newId("msg_"));
        }
        assertThat(ids).hasSize(10_000);
    }
}
