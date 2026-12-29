package ai.agent.flows;

import ai.agent.common.Ids;
import ai.agent.errors.ConflictException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.security.SecretCipher;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Connections of the HTTP and Postgres nodes. The secret is encrypted bound to the connection id and is decrypted only
 * when a node or a test uses it. A connection used by the draft or a version of a flow cannot be deleted.
 */
public class FlowConnectionService {

    private static final Pattern HEADER_NAME = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]{1,100}");
    private static final Set<String> RESERVED_HEADERS = Set.of("authorization", "proxy-authorization", "cookie", "host", "content-length");

    private final FlowConnectionStore store;
    private final FlowStore flows;
    private final SecretCipher cipher;
    private final FlowHttpClient http;
    private final FlowSettings settings;
    private final Clock clock;
    private final ServerDatabase serverDatabase;
    private final PostgresPools pools;

    public FlowConnectionService(FlowConnectionStore store, FlowStore flows, SecretCipher cipher, FlowHttpClient http,
                                 FlowSettings settings, Clock clock, ServerDatabase serverDatabase, PostgresPools pools) {
        this.store = store;
        this.flows = flows;
        this.cipher = cipher;
        this.http = http;
        this.settings = settings;
        this.clock = clock;
        this.serverDatabase = serverDatabase;
        this.pools = pools;
    }

    public List<FlowConnection> list() {
        return store.list();
    }

    public FlowConnection get(String id) {
        return store.find(id).orElseThrow(() -> new NotFoundException("No flow connection found with id '" + id + "'."));
    }

    public synchronized FlowConnection create(FlowConnectionViews.Request request) {
        if (request == null || request.type() == null) {
            throw new ValidationException("type is required: http or postgres.");
        }
        FlowConnection.Type type = type(request.type());
        String id = Ids.newId("fconn_");
        long now = clock.instant().getEpochSecond();
        FlowConnection connection = build(id, request, type, null, now, now);
        store.save(connection);
        return connection;
    }

    public synchronized FlowConnection update(String id, FlowConnectionViews.Request request) {
        FlowConnection current = get(id);
        if (request == null) {
            throw new ValidationException("The body is required.");
        }
        if (request.type() != null && type(request.type()) != current.type()) {
            throw new ValidationException("The type of a connection cannot change; create another connection.");
        }
        FlowConnection connection = build(id, request, current.type(), current, current.createdAt(), clock.instant().getEpochSecond());
        store.save(connection);
        pools.evict(id); // the next execution builds the pool with the new settings
        return connection;
    }

    public synchronized void delete(String id) {
        get(id);
        List<String> users = usedBy(id);
        if (!users.isEmpty()) {
            throw new ConflictException("The connection is used by the flow(s) " + String.join(", ", users)
                    + "; change them before deleting it.");
        }
        store.delete(id);
        pools.evict(id);
    }

    /** 400 when the connection points to the server's own database (AGENT_STORE=postgres). */
    public void refuseServerDatabase(FlowConnection connection) {
        if (connection.postgres() != null && serverDatabase.matches(connection.postgres())) {
            throw new ValidationException("The connection points to the Agent Server's own database (DATABASE_URL); "
                    + "flows cannot use it. Point it to another database.");
        }
    }

    /**
     * Tests settings before they are saved: a new connection, or the edit of {@code id}, whose saved secret is used when
     * the request leaves it empty. Nothing is stored; the name is not required here.
     */
    public FlowConnectionViews.TestResult testDraft(String id, FlowConnectionViews.Request request, String path) {
        if (request == null) {
            throw new ValidationException("The body is required.");
        }
        FlowConnection current = id == null || id.isBlank() ? null : get(id);
        if (current == null && request.type() == null) {
            throw new ValidationException("type is required: http or postgres.");
        }
        FlowConnection.Type type = current != null ? current.type() : type(request.type());
        if (current != null && request.type() != null && type(request.type()) != type) {
            throw new ValidationException("The type of a connection cannot change; create another connection.");
        }
        String name = request.name() != null && !request.name().isBlank() ? request.name() : current != null ? current.name() : "draft";
        FlowConnectionViews.Request named = new FlowConnectionViews.Request(name, request.type(), request.http(), request.postgres());
        long now = clock.instant().getEpochSecond();
        FlowConnection draft = buildUnchecked(current != null ? current.id() : Ids.newId("fconn_"), named, type, current, now);
        return type == FlowConnection.Type.HTTP ? testHttp(draft, path == null ? "" : path) : testPostgres(draft);
    }

    /** {@code select 1} with a connection of its own: ok and duration, or the error without the password. */
    public FlowConnectionViews.TestResult testPostgres(FlowConnection connection) {
        ExecutionSecrets secrets = new ExecutionSecrets();
        long start = clock.millis();
        try {
            refuseServerDatabase(connection);
            String password = secret(connection, secrets);
            try (var single = PostgresPools.single(connection, password);
                 var c = single.getConnection();
                 var s = c.createStatement()) {
                s.execute("select 1");
            }
            return new FlowConnectionViews.TestResult(true, null, clock.millis() - start, null);
        } catch (Exception e) {
            return new FlowConnectionViews.TestResult(false, null, clock.millis() - start, secrets.mask(rootMessage(e)));
        }
    }

    private static String rootMessage(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
        return message.toLowerCase(java.util.Locale.ROOT).contains("password authentication failed")
                ? "Authentication failed: " + message : message;
    }

    /** The flows ("name (id)") whose draft or any version has a node with this connection. */
    public List<String> usedBy(String connectionId) {
        List<String> users = new ArrayList<>();
        for (Flow flow : flows.list()) {
            List<FlowGraph> graphs = new ArrayList<>();
            graphs.add(flow.draft());
            flow.versions().forEach(v -> graphs.add(v.graph()));
            boolean uses = graphs.stream().filter(g -> g != null).flatMap(g -> g.nodes().stream())
                    .anyMatch(n -> n.config() != null && connectionId.equals(n.config().path("connection").asString(null)));
            if (uses) {
                users.add(flow.name() + " (" + flow.id() + ")");
            }
        }
        return users;
    }

    /** The decrypted secret, registered in {@code secrets} so it is masked; null when the connection has none. */
    public String secret(FlowConnection connection, ExecutionSecrets secrets) {
        if (!connection.secretSet()) {
            return null;
        }
        String secret;
        try {
            secret = cipher.decrypt(connection.id(), connection.encryptedSecret());
        } catch (SecretCipher.UnreadableSecretException e) {
            throw new NodeFailure("The secret of connection '" + connection.name() + "' cannot be read: " + e.getMessage()
                    + " Type it again in the connection.");
        }
        secrets.register(secret);
        return secret;
    }

    /** The authentication headers of an HTTP connection; the values are registered in {@code secrets}. */
    public Map<String, String> authHeaders(FlowConnection connection, ExecutionSecrets secrets) {
        Map<String, String> headers = new LinkedHashMap<>();
        FlowConnection.Http h = connection.http();
        String secret = secret(connection, secrets);
        if (secret == null || h.auth() == FlowConnection.AuthType.NONE) {
            return headers;
        }
        switch (h.auth()) {
            case BEARER -> headers.put("Authorization", "Bearer " + secret);
            case BASIC -> {
                String token = Base64.getEncoder().encodeToString((h.username() + ":" + secret).getBytes(StandardCharsets.UTF_8));
                secrets.register(token);
                headers.put("Authorization", "Basic " + token);
            }
            case HEADER -> headers.put(h.headerName(), secret);
            default -> {
            }
        }
        return headers;
    }

    /** A GET on {@code path} of an HTTP connection, with the same guard as the node: status and duration only. */
    public FlowConnectionViews.TestResult testHttp(FlowConnection connection, String path) {
        ExecutionSecrets secrets = new ExecutionSecrets();
        long start = clock.millis();
        try {
            URI uri = join(connection.http().baseUrl(), path == null ? "" : path);
            Map<String, String> headers = new LinkedHashMap<>(connection.http().headers());
            Map<String, String> auth = authHeaders(connection, secrets);
            headers.putAll(auth);
            FlowHttpClient.Response response = http.send(new FlowHttpClient.Request("GET", uri, headers, auth.keySet(), null, null,
                    settings.httpTimeout()));
            return new FlowConnectionViews.TestResult(true, response.status(), clock.millis() - start, null);
        } catch (RuntimeException e) {
            return new FlowConnectionViews.TestResult(false, null, clock.millis() - start, secrets.mask(e.getMessage()));
        }
    }

    /** {@code base} + {@code path}; the result must stay on the host of {@code base}. */
    public static URI join(String base, String path) {
        String p = path.strip();
        if (p.contains("://") && !p.startsWith("/")) {
            throw new NodeFailure("The path '" + p + "' must be relative to the connection's base URL");
        }
        String url = base.replaceAll("/+$", "") + (p.isEmpty() || p.startsWith("/") || p.startsWith("?") ? p : "/" + p);
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw new NodeFailure("Invalid URL '" + url + "': " + e.getReason());
        }
        URI b = URI.create(base);
        if (uri.getHost() == null || !uri.getHost().equalsIgnoreCase(b.getHost()) || uri.getPort() != b.getPort()) {
            throw new NodeFailure("The path '" + p + "' leaves the host of the connection");
        }
        return uri;
    }

    private FlowConnection build(String id, FlowConnectionViews.Request r, FlowConnection.Type type, FlowConnection current,
                                 long createdAt, long updatedAt) {
        String name = r.name() != null ? r.name().strip() : current == null ? null : current.name();
        if (name == null || name.isEmpty() || name.length() > 100) {
            throw new ValidationException("name is required, up to 100 characters.");
        }
        boolean taken = store.list().stream().anyMatch(c -> !c.id().equals(id) && c.name().equalsIgnoreCase(name));
        if (taken) {
            throw new ConflictException("A flow connection named '" + name + "' already exists.");
        }
        return fields(id, name, r, type, current, createdAt, updatedAt);
    }

    /** For a test: the same checks and encryption as {@link #build}, without the name's (nothing is stored). */
    private FlowConnection buildUnchecked(String id, FlowConnectionViews.Request r, FlowConnection.Type type, FlowConnection current, long now) {
        return fields(id, r.name().strip(), r, type, current, now, now);
    }

    private FlowConnection fields(String id, String name, FlowConnectionViews.Request r, FlowConnection.Type type, FlowConnection current,
                                  long createdAt, long updatedAt) {
        String encrypted = current == null ? null : current.encryptedSecret();
        if (type == FlowConnection.Type.HTTP) {
            FlowConnectionViews.HttpRequest h = r.http();
            if (h == null && current == null) {
                throw new ValidationException("http is required for an http connection: base_url, auth and headers.");
            }
            FlowConnection.Http http = http(h, current == null ? null : current.http());
            String secret = h == null || h.auth() == null ? null : h.auth().secret();
            encrypted = secret(id, secret, encrypted);
            if (http.auth() == FlowConnection.AuthType.NONE) {
                encrypted = null;
            } else if (encrypted == null) {
                throw new ValidationException("http.auth.secret is required for auth " + http.auth().json() + ".");
            }
            return new FlowConnection(id, name, type, http, null, encrypted, createdAt, updatedAt);
        }
        FlowConnectionViews.PostgresRequest p = r.postgres();
        if (p == null && current == null) {
            throw new ValidationException("postgres is required for a postgres connection: host, port, database, username, password and ssl_mode.");
        }
        FlowConnection.Postgres postgres = postgres(p, current == null ? null : current.postgres());
        if (serverDatabase.matches(postgres)) {
            throw new ValidationException("The connection points to the Agent Server's own database (DATABASE_URL); "
                    + "flows cannot use it. Point it to another database.");
        }
        encrypted = secret(id, p == null ? null : p.password(), encrypted);
        if (encrypted == null) {
            throw new ValidationException("postgres.password is required.");
        }
        return new FlowConnection(id, name, type, null, postgres, encrypted, createdAt, updatedAt);
    }

    /** null keeps {@code current}; blank removes it; anything else is encrypted. */
    private String secret(String id, String secret, String current) {
        if (secret == null) {
            return current;
        }
        if (secret.isBlank()) {
            return null;
        }
        try {
            return cipher.encrypt(id, secret);
        } catch (SecretCipher.KeyUnavailableException e) {
            throw new ValidationException("The secret cannot be stored: " + e.getMessage());
        }
    }

    private static FlowConnection.Http http(FlowConnectionViews.HttpRequest h, FlowConnection.Http current) {
        String baseUrl = h != null && h.baseUrl() != null ? h.baseUrl().strip() : current == null ? null : current.baseUrl();
        validateBaseUrl(baseUrl);
        FlowConnectionViews.AuthRequest a = h == null ? null : h.auth();
        FlowConnection.AuthType auth = a != null && a.type() != null ? authType(a.type())
                : current == null ? FlowConnection.AuthType.NONE : current.auth();
        String username = a != null && a.username() != null ? a.username() : current == null ? null : current.username();
        String headerName = a != null && a.headerName() != null ? a.headerName().strip() : current == null ? null : current.headerName();
        if (auth == FlowConnection.AuthType.BASIC && (username == null || username.isBlank() || username.contains(":"))) {
            throw new ValidationException("http.auth.username is required for basic auth, without ':'.");
        }
        if (auth == FlowConnection.AuthType.HEADER && (headerName == null || !HEADER_NAME.matcher(headerName).matches())) {
            throw new ValidationException("http.auth.header_name must be a valid header name for header auth.");
        }
        Map<String, String> headers = h != null && h.headers() != null ? h.headers() : current == null ? Map.of() : current.headers();
        for (Map.Entry<String, String> e : headers.entrySet()) {
            if (!HEADER_NAME.matcher(e.getKey()).matches()) {
                throw new ValidationException("http.headers: '" + e.getKey() + "' is not a valid header name.");
            }
            if (RESERVED_HEADERS.contains(e.getKey().toLowerCase(Locale.ROOT))) {
                throw new ValidationException("http.headers cannot set " + e.getKey() + ": use auth, which keeps the value encrypted.");
            }
            if (e.getValue() == null || e.getValue().contains("\r") || e.getValue().contains("\n")) {
                throw new ValidationException("http.headers: the value of " + e.getKey() + " cannot be empty or have line breaks.");
            }
        }
        return new FlowConnection.Http(baseUrl, auth,
                auth == FlowConnection.AuthType.BASIC ? username : null,
                auth == FlowConnection.AuthType.HEADER ? headerName : null, headers);
    }

    private static void validateBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new ValidationException("http.base_url is required.");
        }
        URI uri;
        try {
            uri = new URI(baseUrl);
        } catch (URISyntaxException e) {
            throw new ValidationException("http.base_url is not a valid URL: " + e.getReason());
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https") || uri.getHost() == null) {
            throw new ValidationException("http.base_url must be an http or https URL with a host.");
        }
        if (uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null || baseUrl.contains("{{")) {
            throw new ValidationException("http.base_url cannot have credentials, query, fragment or expressions.");
        }
    }

    private static FlowConnection.Postgres postgres(FlowConnectionViews.PostgresRequest p, FlowConnection.Postgres current) {
        String host = p != null && p.host() != null ? p.host().strip() : current == null ? null : current.host();
        int port = p != null && p.port() != null ? p.port() : current == null ? 5432 : current.port();
        String database = p != null && p.database() != null ? p.database().strip() : current == null ? null : current.database();
        String username = p != null && p.username() != null ? p.username().strip() : current == null ? null : current.username();
        FlowConnection.SslMode ssl = p != null && p.sslMode() != null ? sslMode(p.sslMode()) : current == null ? FlowConnection.SslMode.REQUIRE : current.sslMode();
        FlowConnection.Provider provider = p != null && p.provider() != null ? provider(p.provider())
                : current == null ? FlowConnection.Provider.POSTGRES : current.provider();
        boolean transactionPooler = p != null && p.transactionPooler() != null ? p.transactionPooler()
                : current != null && current.transactionPooler();
        if (host == null || host.isEmpty() || host.contains("/") || host.contains("?")) {
            throw new ValidationException("postgres.host is required: a host name or IP.");
        }
        if (port < 1 || port > 65535) {
            throw new ValidationException("postgres.port must be between 1 and 65535.");
        }
        if (database == null || database.isEmpty() || username == null || username.isEmpty()) {
            throw new ValidationException("postgres.database and postgres.username are required.");
        }
        return new FlowConnection.Postgres(host, port, database, username, ssl, provider, transactionPooler);
    }

    private static FlowConnection.Type type(String type) {
        return switch (type.strip().toLowerCase(Locale.ROOT)) {
            case "http" -> FlowConnection.Type.HTTP;
            case "postgres" -> FlowConnection.Type.POSTGRES;
            default -> throw new ValidationException("type must be http or postgres, got '" + type + "'.");
        };
    }

    private static FlowConnection.AuthType authType(String type) {
        try {
            return FlowConnection.AuthType.valueOf(type.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ValidationException("http.auth.type must be none, bearer, basic or header, got '" + type + "'.");
        }
    }

    private static FlowConnection.Provider provider(String provider) {
        for (FlowConnection.Provider p : FlowConnection.Provider.values()) {
            if (p.json().equalsIgnoreCase(provider.strip())) {
                return p;
            }
        }
        throw new ValidationException("postgres.provider must be postgres or supabase, got '" + provider + "'.");
    }

    private static FlowConnection.SslMode sslMode(String mode) {
        for (FlowConnection.SslMode m : FlowConnection.SslMode.values()) {
            if (m.json().equalsIgnoreCase(mode.strip())) {
                return m;
            }
        }
        throw new ValidationException("postgres.ssl_mode must be disable, require or verify-full, got '" + mode + "'.");
    }

    /** The node's timeout: its own (seconds), never past the flow's time limit. */
    static Duration timeout(Duration configured, Duration remaining) {
        return configured.compareTo(remaining) < 0 ? configured : remaining;
    }
}
