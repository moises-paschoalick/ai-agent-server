package ai.agent.mcp;

import ai.agent.assistants.AssistantRepository;
import ai.agent.assistants.McpLinks;
import ai.agent.common.Ids;
import ai.agent.errors.ApiException;
import ai.agent.errors.ConflictException;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.flows.ExecutionSecrets;
import ai.agent.security.SecretCipher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * The MCP servers: a server is saved only after it answers, and its list of tools changes only when someone accepts the
 * change they were shown. The credential is encrypted bound to the id of the server and is not sent to another origin.
 */
@Service
public class McpServerService implements McpLinks {

    private static final Pattern HEADER_NAME = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]{1,100}");
    /** Written by the connection itself. */
    private static final Set<String> RESERVED_HEADERS = Set.of("host", "content-length", "content-type", "accept", "connection",
            "transfer-encoding", "mcp-session-id", "mcp-protocol-version");
    private static final Pattern CREDENTIAL_PARAMETER = Pattern.compile(
            ".*(apikey|accesskey|privatekey|secretkey|secret|token|password|passwd|pwd|credentials?|authorization|signature)|key|auth|bearer|jwt|sig");
    private static final JsonMapper CANONICAL = JsonMapper.builder().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();

    private final McpServerStore store;
    private final McpClients clients;
    private final AssistantRepository assistants;
    private final SecretCipher cipher;
    private final Clock clock;

    public McpServerService(McpServerStore store, McpClients clients, AssistantRepository assistants, SecretCipher cipher, Clock clock) {
        this.store = store;
        this.clients = clients;
        this.assistants = assistants;
        this.cipher = cipher;
        this.clock = clock;
    }

    public List<McpServer> list() {
        return store.list();
    }

    public McpServer get(String id) {
        return store.find(id).orElseThrow(() -> new NotFoundException("No MCP server found with id '" + id + "'."));
    }

    /** The assistants with an item of this server. */
    List<McpViews.User> users(String id) {
        return assistants.findAll().stream().filter(a -> a.mcp().stream().anyMatch(m -> m.serverId().equals(id)))
                .map(a -> new McpViews.User(a.id(), a.name())).toList();
    }

    @Override
    public Optional<List<McpTool>> tools(String serverId) {
        return store.find(serverId).map(McpServer::tools);
    }

    public McpServer create(McpViews.Request request) {
        long now = now();
        McpServer server = settings(new McpServer(Ids.newId("mcps_"), null, null, null, null, null, null, now, now, now), request);
        refuseTakenName(server);
        McpServer connected = server.withTools(connect(server), now);
        save(connected, true);
        return connected;
    }

    public McpServer update(String id, McpViews.Request request) {
        McpServer current = get(id);
        McpServer server = settings(current, request);
        refuseTakenName(server);
        boolean reconnect = !server.url().equals(current.url()) || server.auth() != current.auth()
                || !Objects.equals(server.headerName(), current.headerName())
                || !Objects.equals(server.encryptedSecret(), current.encryptedSecret());
        if (reconnect) {
            List<McpTool> tools = connect(server);
            McpViews.Changes changes = changes(current.tools(), tools);
            if (!changes.none()) {
                accept(changes, request.digest());
                server = server.withTools(tools, now());
            }
        }
        save(server, false);
        clients.forget(id);
        return server;
    }

    public synchronized void delete(String id) {
        get(id);
        List<String> users = users(id).stream().map(u -> (u.name() == null || u.name().isBlank() ? "(no name)" : u.name()) + " (" + u.id() + ")").toList();
        if (!users.isEmpty()) {
            throw new ConflictException("The MCP server is used by the assistant(s) " + String.join(", ", users)
                    + "; remove it from them before deleting it.");
        }
        store.delete(id);
        clients.forget(id);
    }

    /** What changed in the service since the list was accepted; nothing is saved. */
    public McpViews.Changes check(String id) {
        McpServer server = get(id);
        return changes(server.tools(), connect(server));
    }

    /** Saves the list of {@code digest}, unless the service changed again. */
    public McpServer refresh(String id, String digest) {
        if (digest == null || digest.isBlank()) {
            throw new ValidationException("digest is required: it comes from the check.");
        }
        McpServer server = get(id);
        List<McpTool> tools = connect(server);
        accept(changes(server.tools(), tools), digest);
        McpServer refreshed = server.withTools(tools, now());
        save(refreshed, false);
        return refreshed;
    }

    /** A call for the model, on the server as it is now. */
    McpClients.Result call(McpServer server, String tool, String argumentsJson, BooleanSupplier cancelled) {
        ExecutionSecrets secrets = new ExecutionSecrets();
        McpClients.Endpoint endpoint = endpoint(server, secrets);
        try {
            McpClients.Result result = clients.call(endpoint, tool, argumentsJson, cancelled);
            return new McpClients.Result(secrets.mask(result.text()), result.error());
        } catch (McpFailure e) {
            throw new McpFailure(e.code(), secrets.mask(e.getMessage()));
        }
    }

    private List<McpTool> connect(McpServer server) {
        ExecutionSecrets secrets = new ExecutionSecrets();
        try {
            return clients.tools(endpoint(server, secrets));
        } catch (McpFailure e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request_error", "mcp_connection_failed", secrets.mask(e.getMessage()));
        }
    }

    private McpClients.Endpoint endpoint(McpServer server, ExecutionSecrets secrets) {
        Map<String, String> headers = Map.of();
        if (server.auth() != McpServer.Auth.NONE) {
            String secret;
            try {
                secret = cipher.decrypt(server.id(), server.encryptedSecret());
            } catch (SecretCipher.UnreadableSecretException e) {
                throw new McpFailure(McpFailure.UNAUTHORIZED, "The credential cannot be read: " + e.getMessage() + " Type it again.");
            }
            secrets.register(secret);
            headers = server.auth() == McpServer.Auth.BEARER ? Map.of("Authorization", "Bearer " + secret) : Map.of(server.headerName(), secret);
        }
        return new McpClients.Endpoint(server.id(), URI.create(server.url()), headers);
    }

    /** {@code current} with what the request says; nothing is sent to the address here. */
    private McpServer settings(McpServer current, McpViews.Request r) {
        if (r == null) {
            throw new ValidationException("The body is required.");
        }
        String name = r.name() == null ? current.name() : r.name().strip();
        if (name == null || name.isEmpty() || name.length() > 100) {
            throw new ValidationException("name is required, up to 100 characters.");
        }
        String url = r.url() == null ? current.url() : r.url().strip();
        checkUrl(url);
        McpViews.AuthRequest a = r.auth() == null ? new McpViews.AuthRequest(null, null, null) : r.auth();
        McpServer.Auth auth = a.type() == null ? current.auth() : auth(a.type());
        if (auth == McpServer.Auth.NONE) {
            return new McpServer(current.id(), name, url, auth, null, null, current.tools(), current.toolsUpdatedAt(), current.createdAt(), now());
        }
        String header = null;
        if (auth == McpServer.Auth.HEADER) {
            header = a.headerName() == null ? current.headerName() : a.headerName().strip();
            if (header == null || !HEADER_NAME.matcher(header).matches() || RESERVED_HEADERS.contains(header.toLowerCase(Locale.ROOT))) {
                throw new ValidationException("auth.header_name must be the name of the header that takes the credential.");
            }
        }
        String encrypted = current.encryptedSecret();
        if (a.secret() != null && !a.secret().isBlank()) {
            encrypted = encrypt(current.id(), a.secret().strip());
        } else if (encrypted == null) {
            throw new ValidationException("auth.secret is required for auth " + auth.json() + ".");
        } else if (!McpServer.origin(url).equals(McpServer.origin(current.url()))) {
            throw new ValidationException("The address changed, so auth.secret must be sent again: the stored one is not sent to another address.");
        }
        return new McpServer(current.id(), name, url, auth, header, encrypted, current.tools(), current.toolsUpdatedAt(), current.createdAt(), now());
    }

    private String encrypt(String id, String secret) {
        if (secret.chars().anyMatch(c -> c < 0x20 || c > 0x7e)) {
            throw new ValidationException("auth.secret has characters that a header does not take.");
        }
        try {
            return cipher.encrypt(id, secret);
        } catch (SecretCipher.KeyUnavailableException e) {
            throw new ValidationException("The credential cannot be stored: " + e.getMessage());
        }
    }

    /** The messages never repeat the URL, which may have a credential. */
    private void checkUrl(String url) {
        if (url == null || url.isBlank()) {
            throw new ValidationException("url is required.");
        }
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw new ValidationException("url is not a valid URL.");
        }
        if (uri.getHost() == null || !"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) {
            throw new ValidationException("url must be an https URL with a host.");
        }
        if (uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
            throw new ValidationException("url cannot have a user, a password or a fragment; send the credential in auth.");
        }
        for (String parameter : uri.getRawQuery() == null ? new String[0] : uri.getRawQuery().split("&")) {
            String name = decoded(parameter.split("=", 2)[0]);
            if (CREDENTIAL_PARAMETER.matcher(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "")).matches()) {
                throw new ValidationException("url has a credential in the parameter '" + name + "'; send it in auth, which keeps it encrypted.");
            }
        }
        try {
            clients.checkAddress(uri);
        } catch (McpFailure e) {
            throw new ValidationException(e.getMessage());
        }
    }

    private static String decoded(String text) {
        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return text;
        }
    }

    private static McpServer.Auth auth(String type) {
        try {
            return McpServer.Auth.valueOf(type.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ValidationException("auth.type must be none, bearer or header.");
        }
    }

    private void refuseTakenName(McpServer server) {
        if (store.list().stream().anyMatch(s -> !s.id().equals(server.id()) && s.name().equalsIgnoreCase(server.name()))) {
            throw new ConflictException("An MCP server named '" + server.name() + "' already exists.");
        }
    }

    /** The connection was made outside the lock, so what it depended on is checked again. */
    private synchronized void save(McpServer server, boolean isNew) {
        if (!isNew) {
            get(server.id());
        }
        refuseTakenName(server);
        store.save(server);
    }

    private static void accept(McpViews.Changes changes, String digest) {
        if (!changes.digest().equals(digest)) {
            throw new McpToolsChangedException(changes);
        }
    }

    static McpViews.Changes changes(List<McpTool> before, List<McpTool> after) {
        List<McpViews.ToolView> added = new ArrayList<>();
        List<McpViews.Change> changed = new ArrayList<>();
        for (McpTool tool : after) {
            McpTool old = find(before, tool.name());
            if (old == null) {
                added.add(McpViews.ToolView.of(tool));
            } else if (!canonical(old).equals(canonical(tool))) {
                changed.add(new McpViews.Change(tool.name(), McpViews.ToolView.of(old), McpViews.ToolView.of(tool)));
            }
        }
        List<McpViews.ToolView> removed = before.stream().filter(t -> find(after, t.name()) == null).map(McpViews.ToolView::of).toList();
        return new McpViews.Changes(digest(after), added, changed, removed);
    }

    private static McpTool find(List<McpTool> tools, String name) {
        return tools.stream().filter(t -> t.name().equals(name)).findFirst().orElse(null);
    }

    private static String canonical(Object value) {
        return CANONICAL.writeValueAsString(value);
    }

    private static String digest(List<McpTool> tools) {
        String text = canonical(tools.stream().sorted(Comparator.comparing(McpTool::name)).toList());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }
}
