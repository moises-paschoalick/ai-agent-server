package ai.agent.flows;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.Map;

/** JSON of /flow-connections. Secrets have no field here, only whether they are set. */
public final class FlowConnectionViews {

    private FlowConnectionViews() {
    }

    /** Body of POST and PUT. A secret left out (null) keeps the stored one; an empty one removes it. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Request(String name, String type, HttpRequest http, PostgresRequest postgres) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record HttpRequest(String baseUrl, AuthRequest auth, Map<String, String> headers) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record AuthRequest(String type, String username, String headerName, String secret) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record PostgresRequest(String host, Integer port, String database, String username, String password, String sslMode,
                                  String provider, Boolean transactionPooler) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record View(String id, String object, String name, String type, HttpView http, PostgresView postgres, boolean secretSet,
                       long createdAt, long updatedAt) {

        public static View of(FlowConnection c) {
            HttpView http = c.http() == null ? null : new HttpView(c.http().baseUrl(),
                    new AuthView(c.http().auth().json(), c.http().username(), c.http().headerName(), c.secretSet()), c.http().headers());
            PostgresView postgres = c.postgres() == null ? null : new PostgresView(c.postgres().host(), c.postgres().port(),
                    c.postgres().database(), c.postgres().username(), c.postgres().sslMode().json(), c.postgres().provider().json(),
                    c.postgres().transactionPooler(), c.secretSet());
            return new View(c.id(), "flow_connection", c.name(), c.type().json(), http, postgres, c.secretSet(), c.createdAt(), c.updatedAt());
        }
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record HttpView(String baseUrl, AuthView auth, Map<String, String> headers) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AuthView(String type, String username, String headerName, boolean secretSet) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record PostgresView(String host, int port, String database, String username, String sslMode, String provider,
                               boolean transactionPooler, boolean secretSet) {}

    /** Result of POST /flow-connections/{id}/test: never the body or the secrets. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TestResult(boolean ok, Integer status, long durationMs, String error) {}
}
