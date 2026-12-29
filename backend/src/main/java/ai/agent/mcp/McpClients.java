package ai.agent.mcp;

import ai.agent.flows.BlockedDestinationException;
import ai.agent.flows.GuardedDnsResolver;
import ai.agent.security.SecretMasker;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.exception.HttpException;
import dev.langchain4j.exception.ToolExecutionException;
import dev.langchain4j.http.client.apache.ApacheHttpClient;
import dev.langchain4j.internal.JsonSchemaElementJsonUtils;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpApplicationErrorException;
import dev.langchain4j.mcp.client.McpToolMetadataKeys;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.service.tool.ToolExecutionResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.impl.async.HttpAsyncClients;
import org.apache.hc.client5.http.impl.nio.PoolingAsyncClientConnectionManager;
import org.apache.hc.client5.http.impl.nio.PoolingAsyncClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/**
 * The only class that knows the MCP library. Every connection goes through one HTTP client that checks the address it
 * connects to and follows no redirect. A call has an MCP client of its own, kept for the next one when it works and
 * thrown away when it fails, since the library would keep reconnecting by itself. A call is never repeated here.
 */
@Slf4j
@Component
public class McpClients implements AutoCloseable {

    static final int MAX_RESPONSE = 1024 * 1024;
    private static final Duration CONNECT = Duration.ofSeconds(15);
    /** The server is asked first for the newest protocol; an old one may never answer. */
    private static final Duration DETECTION = Duration.ofSeconds(5);
    private static final Duration CALL = Duration.ofSeconds(30);
    private static final Duration IDLE = Duration.ofMinutes(10);
    private static final Duration NOTICE = Duration.ofSeconds(2);
    private static final int MAX_IDLE = 4;
    private static final long POLL_MS = 200;

    /** Where to connect. {@code headers} has the credential, so it is never printed. */
    public record Endpoint(String serverId, URI url, Map<String, String> headers) {

        public Endpoint {
            headers = Map.copyOf(headers);
        }

        @Override
        public String toString() {
            return "Endpoint[" + serverId + "]";
        }
    }

    /** {@code error}: the tool itself said it failed, and {@code text} is what it said. */
    public record Result(String text, boolean error) {}

    private record Idle(DefaultMcpClient client, long since) {}

    private final McpSettings settings;
    private final Duration callTimeout;
    private final PoolingAsyncClientConnectionManager connections;
    /** Has no close: its threads are daemons, and closing the connections is what is left to do. */
    private final ApacheHttpClient http;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<Endpoint, Deque<Idle>> idle = new HashMap<>();

    @Autowired
    public McpClients(McpSettings settings) {
        this(settings, SystemDefaultDnsResolver.INSTANCE, CALL);
    }

    McpClients(McpSettings settings, DnsResolver dns, Duration callTimeout) {
        this.settings = settings;
        this.callTimeout = callTimeout;
        this.connections = PoolingAsyncClientConnectionManagerBuilder.create()
                .setDnsResolver(new GuardedDnsResolver(dns, settings::allowsHost, McpSettings.ALLOWED_HOSTS))
                .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(Timeout.of(CONNECT)).build())
                .setMaxConnTotal(50)
                .setMaxConnPerRoute(20)
                .build();
        this.http = ApacheHttpClient.builder()
                .httpAsyncClientBuilder(HttpAsyncClients.custom()
                        .setConnectionManager(connections)
                        .disableRedirectHandling()
                        .disableAutomaticRetries()
                        .disableCookieManagement()
                        .disableAuthCaching()
                        .setUserAgent("agent-server"))
                .readTimeout(CALL.plusSeconds(5))
                .build();
    }

    /** Connects and reads the tools. */
    public List<McpTool> tools(Endpoint endpoint) {
        long deadline = System.nanoTime() + CONNECT.toNanos();
        DefaultMcpClient client = open(endpoint, deadline, () -> false);
        try {
            return await(executor.submit(() -> client.listTools()), deadline, () -> false).stream().map(McpClients::tool).toList();
        } catch (ExecutionException e) {
            throw failure(e.getCause(), endpoint);
        } finally {
            close(client);
        }
    }

    /** One call of a tool; {@code cancelled} is asked while waiting. */
    public Result call(Endpoint endpoint, String tool, String argumentsJson, BooleanSupplier cancelled) {
        long deadline = System.nanoTime() + callTimeout.toNanos();
        DefaultMcpClient client = borrow(endpoint);
        if (client == null) {
            client = open(endpoint, deadline, cancelled);
        }
        boolean healthy = false;
        try {
            CompletableFuture<ToolExecutionResult> answer = client.executeToolAsync(
                    ToolExecutionRequest.builder().name(tool).arguments(argumentsJson).build(), null);
            String text = await(answer, deadline, cancelled).resultText();
            healthy = true;
            return new Result(text, false);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            // What the tool or the protocol answered: the connection is fine, and the text is for the model
            if (cause instanceof McpApplicationErrorException
                    || cause instanceof ToolExecutionException t && (t.errorCode() != null || t.getCause() == null)) {
                healthy = true;
                return new Result(cause.getMessage() == null ? "The tool failed." : cause.getMessage(), true);
            }
            throw failure(cause, endpoint);
        } finally {
            if (healthy) {
                giveBack(endpoint, client);
            } else {
                closeAfterNotice(client);
            }
        }
    }

    /** Closes what is kept for a server that was changed or removed. */
    public void forget(String serverId) {
        synchronized (idle) {
            idle.entrySet().removeIf(e -> {
                if (!e.getKey().serverId().equals(serverId)) {
                    return false;
                }
                e.getValue().forEach(i -> close(i.client()));
                return true;
            });
        }
    }

    /** The schema kept in {@link McpTool#parameters}, for the model. */
    static ToolSpecification specification(String name, McpTool tool) {
        return ToolSpecification.builder().name(name).description(tool.description())
                .parameters((JsonObjectSchema) JsonSchemaElementJsonUtils.fromMap(tool.parameters())).build();
    }

    private static McpTool tool(ToolSpecification t) {
        Map<String, Object> parameters = t.parameters() == null ? Map.of("type", "object")
                : JsonSchemaElementJsonUtils.toMap(t.parameters());
        McpTool tool = new McpTool(t.name(), t.description(), parameters,
                Boolean.TRUE.equals(t.metadata().get(McpToolMetadataKeys.READ_ONLY_HINT)), null);
        return new McpTool(tool.name(), tool.description(), tool.parameters(), tool.readOnly(), problem(tool));
    }

    private static String problem(McpTool tool) {
        if (!tool.name().matches("[A-Za-z0-9_-]{1,64}")) {
            return "The name has characters the models do not take, or more than 64.";
        }
        try {
            specification(tool.name(), tool);
            return null;
        } catch (RuntimeException e) {
            return "The parameters are in a format the models do not take.";
        }
    }

    private DefaultMcpClient open(Endpoint endpoint, long deadline, BooleanSupplier cancelled) {
        checkAddress(endpoint.url());
        CompletableFuture<DefaultMcpClient> opening = new CompletableFuture<>();
        Future<?> task = executor.submit(() -> {
            try {
                DefaultMcpClient client = connect(endpoint);
                if (!opening.complete(client)) {
                    close(client);
                }
            } catch (Throwable e) {
                opening.completeExceptionally(e);
            }
        });
        try {
            return await(opening, deadline, cancelled);
        } catch (ExecutionException e) {
            throw failure(e.getCause(), endpoint);
        } finally {
            task.cancel(true);
        }
    }

    private DefaultMcpClient connect(Endpoint endpoint) {
        StreamableHttpMcpTransport transport = StreamableHttpMcpTransport.builder()
                .url(endpoint.url().toString())
                .customHeaders(endpoint.headers())
                .httpClient(http)
                // Not on the threads of the HTTP client, which serve every server
                .executor(executor)
                .maxMessageSize(MAX_RESPONSE)
                .build();
        return DefaultMcpClient.builder()
                .key(endpoint.serverId())
                .clientName("agent-server")
                .transport(transport)
                .initializationTimeout(CONNECT)
                .protocolDetectionTimeout(DETECTION)
                // The wait and its limit are in await
                .toolExecutionTimeout(CALL.multipliedBy(2))
                .autoHealthCheck(false)
                .reconnectInterval(Duration.ZERO)
                .subscribeToToolListChanges(false)
                .subscribeToPromptListChanges(false)
                .subscribeToResourceListChanges(false)
                .toolResultConverter((content, error) -> ToolExecutionResult.builder().resultText(text(content)).isError(error).build())
                .build();
    }

    /** Text as it is; anything else as a line that says what was left out. */
    private static String text(List<Map<String, Object>> content) {
        return content.stream().map(part -> {
            if ("text".equals(part.get("type"))) {
                return String.valueOf(part.get("text"));
            }
            if (part.get("resource") instanceof Map<?, ?> resource && resource.get("text") instanceof String text) {
                return text;
            }
            return "[" + part.get("type") + " omitted]";
        }).collect(Collectors.joining("\n"));
    }

    /** https, or a host the owner allowed, and never an internal IP. Names are checked when they are resolved. */
    void checkAddress(URI url) {
        String host = url.getHost();
        if (!"https".equalsIgnoreCase(url.getScheme()) && !settings.allowsHost(host)) {
            throw new McpFailure(McpFailure.BLOCKED, "Only https is accepted, unless the host is in " + McpSettings.ALLOWED_HOSTS + ".");
        }
        try {
            GuardedDnsResolver.checkLiteral(host, settings::allowsHost, McpSettings.ALLOWED_HOSTS);
        } catch (UnknownHostException e) {
            throw new McpFailure(McpFailure.BLOCKED, e.getMessage());
        }
    }

    private static <T> T await(Future<T> future, long deadline, BooleanSupplier cancelled) throws ExecutionException {
        while (true) {
            try {
                return future.get(POLL_MS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                if (cancelled.getAsBoolean()) {
                    future.cancel(true);
                    throw new McpFailure(McpFailure.CANCELLED, "Cancelled.");
                }
                if (System.nanoTime() > deadline) {
                    future.cancel(true);
                    throw new McpFailure(McpFailure.TIMEOUT, "The MCP server did not answer in time.");
                }
            } catch (InterruptedException e) {
                future.cancel(true);
                Thread.currentThread().interrupt();
                throw new McpFailure(McpFailure.CANCELLED, "Interrupted.");
            }
        }
    }

    private static McpFailure failure(Throwable error, Endpoint endpoint) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof BlockedDestinationException) {
                return new McpFailure(McpFailure.BLOCKED, t.getMessage());
            }
            if (t instanceof HttpException h) {
                return h.statusCode() == 401 || h.statusCode() == 403
                        ? new McpFailure(McpFailure.UNAUTHORIZED, "The MCP server refused the credential (HTTP " + h.statusCode() + ").")
                        : new McpFailure(McpFailure.UNAVAILABLE, "The MCP server answered HTTP " + h.statusCode()
                                + (h.statusCode() / 100 == 3 ? "; redirects are not followed, so use the final address." : "."));
            }
            if (t instanceof SocketTimeoutException || t instanceof TimeoutException
                    || t instanceof dev.langchain4j.exception.TimeoutException) {
                return new McpFailure(McpFailure.TIMEOUT, "The MCP server did not answer in time.");
            }
            if (t instanceof UnknownHostException) {
                return new McpFailure(McpFailure.UNAVAILABLE, "Unknown host " + endpoint.url().getHost() + ".");
            }
            if (t.getMessage() != null && t.getMessage().contains("exceeds the maximum size")) {
                return new McpFailure(McpFailure.TOO_LARGE, "The answer of the MCP server is larger than 1 MB.");
            }
        }
        log.debug("MCP server {} failed", endpoint.serverId(), error);
        return new McpFailure(McpFailure.UNAVAILABLE, "The address did not answer as an MCP server over Streamable HTTP: "
                + SecretMasker.mask(root(error)));
    }

    private static String root(Throwable error) {
        Throwable t = error;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    private DefaultMcpClient borrow(Endpoint endpoint) {
        synchronized (idle) {
            closeOld();
            Deque<Idle> kept = idle.get(endpoint);
            return kept == null || kept.isEmpty() ? null : kept.pop().client();
        }
    }

    private void giveBack(Endpoint endpoint, DefaultMcpClient client) {
        synchronized (idle) {
            closeOld();
            Deque<Idle> kept = idle.computeIfAbsent(endpoint, e -> new ArrayDeque<>());
            if (kept.size() < MAX_IDLE) {
                kept.push(new Idle(client, System.nanoTime()));
                return;
            }
        }
        close(client);
    }

    private void closeOld() {
        long limit = System.nanoTime() - IDLE.toNanos();
        idle.values().removeIf(kept -> {
            kept.removeIf(i -> {
                if (i.since() - limit > 0) {
                    return false;
                }
                close(i.client());
                return true;
            });
            return kept.isEmpty();
        });
    }

    /** Leaves time for the notice that the call was given up, which is sent in the background. */
    private void closeAfterNotice(DefaultMcpClient client) {
        executor.execute(() -> {
            try {
                Thread.sleep(NOTICE);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            close(client);
        });
    }

    private static void close(DefaultMcpClient client) {
        try {
            client.close();
        } catch (Exception e) {
            log.debug("Could not close an MCP client", e);
        }
    }

    @Override
    public void close() {
        synchronized (idle) {
            idle.values().forEach(kept -> kept.forEach(i -> close(i.client())));
            idle.clear();
        }
        executor.shutdownNow();
        connections.close();
    }
}
