package com.agentcore.persistence;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseUrlTest {

    @Test
    void railwayFormatBecomesJdbcWithSeparateCredentials() {
        DatabaseUrl url = DatabaseUrl.parse("postgresql://app:s%40gredo@db.railway.internal:5432/railway?sslmode=require");

        assertThat(url.jdbcUrl()).isEqualTo("jdbc:postgresql://db.railway.internal:5432/railway?sslmode=require");
        assertThat(url.username()).isEqualTo("app");
        assertThat(url.password()).isEqualTo("s@gredo");
        assertThat(url.masked()).isEqualTo("postgresql://app:***@db.railway.internal:5432/railway?sslmode=require");
        assertThat(url.toString()).doesNotContain("gredo");
    }

    @Test
    void postgresSchemeAndNoCredentials() {
        DatabaseUrl url = DatabaseUrl.parse("postgres://localhost/agentcore");

        assertThat(url.jdbcUrl()).isEqualTo("jdbc:postgresql://localhost/agentcore");
        assertThat(url.username()).isNull();
        assertThat(url.password()).isNull();
        assertThat(url.masked()).isEqualTo("postgresql://localhost/agentcore");
    }

    @Test
    void jdbcUrlPassesThroughWithThePasswordMasked() {
        DatabaseUrl url = DatabaseUrl.parse("jdbc:postgresql://db:5432/agentcore?user=app&password=segredo");

        assertThat(url.jdbcUrl()).isEqualTo("jdbc:postgresql://db:5432/agentcore?user=app&password=segredo");
        assertThat(url.masked()).isEqualTo("jdbc:postgresql://db:5432/agentcore?user=app&password=***");
    }

    @Test
    void missingOrForeignUrlsAreRejectedWithoutEchoingThem() {
        assertThatThrownBy(() -> DatabaseUrl.parse(" ")).hasMessageContaining("DATABASE_URL is required");
        assertThatThrownBy(() -> DatabaseUrl.parse("mysql://app:segredo@db/x"))
                .hasMessageContaining("DATABASE_URL")
                .hasMessageNotContaining("segredo");
    }
}
