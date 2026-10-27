package com.agentcore.configuration;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** Run from backend/, the server reads the monorepo's root .env first and a local .env on top of it. */
class EnvFileImportTest {

    @Test
    void rootEnvIsImportedBeforeTheLocalOne() throws Exception {
        Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

        assertThat(properties.getProperty("spring.config.import"))
                .isEqualTo("optional:file:../.env[.properties],optional:file:.env[.properties]");
    }
}
