package com.agentcore.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

/** Without PORT the server uses 8080 (checked on the environment, so no real port is taken). */
@SpringBootTest
class ServerPortDefaultTest {

    @Autowired
    private Environment environment;

    @Test
    void defaultsTo8080() {
        assertThat(environment.getProperty("PORT")).isNull();
        assertThat(environment.getProperty("server.port")).isEqualTo("8080");
    }
}
