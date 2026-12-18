package ai.agent.flows;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.Map;

/**
 * Where a node connects: an HTTP API or a PostgreSQL database. The secret (token, Basic password, header value
 * or database password) is stored only encrypted, bound to the id, and never leaves the server.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record FlowConnection(String id, String name, Type type, Http http, Postgres postgres, String encryptedSecret,
                             long createdAt, long updatedAt) {

    public enum Type {
        HTTP, POSTGRES;

        public String json() {
            return name().toLowerCase();
        }
    }

    public enum AuthType {
        NONE, BEARER, BASIC, HEADER;

        public String json() {
            return name().toLowerCase();
        }
    }

    /** {@code username} only for BASIC; {@code headerName} only for HEADER. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Http(String baseUrl, AuthType auth, String username, String headerName, Map<String, String> headers) {

        public Http {
            auth = auth == null ? AuthType.NONE : auth;
            headers = headers == null ? Map.of() : Map.copyOf(headers);
        }
    }

    public enum SslMode {
        DISABLE, REQUIRE, VERIFY_FULL;

        public String json() {
            return name().toLowerCase().replace('_', '-');
        }

        /** The value of the driver's {@code sslmode}. */
        public String jdbc() {
            return json();
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Postgres(String host, int port, String database, String username, SslMode sslMode) {

        public Postgres {
            sslMode = sslMode == null ? SslMode.REQUIRE : sslMode;
        }
    }

    public boolean secretSet() {
        return encryptedSecret != null && !encryptedSecret.isBlank();
    }
}
