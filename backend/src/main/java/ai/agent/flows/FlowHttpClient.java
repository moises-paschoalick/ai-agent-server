package ai.agent.flows;

import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.net.InetAddressUtils;
import org.apache.hc.core5.util.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * The HTTP client of the flows: destinations checked by {@link GuardedDnsResolver} and, for an IP in the URL, before
 * the request; no system proxy, cookies or automatic retries; redirects followed here, only for GET, up to
 * {@value #MAX_REDIRECTS}, each one checked again, and without the authentication headers when the origin changes.
 * Each request has a total timeout, and the body is read up to {@code AGENT_FLOWS_HTTP_MAX_BYTES}.
 */
public class FlowHttpClient implements AutoCloseable {

    static final int MAX_REDIRECTS = 5;
    private static final Set<Integer> REDIRECTS = Set.of(301, 302, 303, 307, 308);

    /** {@code sensitiveHeaders}: dropped when a redirect goes to another origin. */
    public record Request(String method, URI uri, Map<String, String> headers, Set<String> sensitiveHeaders, byte[] body,
                          String contentType, Duration timeout) {}

    /** Header names in lower case; repeated headers joined with ", ". */
    public record Response(int status, Map<String, String> headers, byte[] body, String contentType, URI uri) {}

    private final FlowSettings settings;
    private final CloseableHttpClient client;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "flow-http-timeout");
        t.setDaemon(true);
        return t;
    });

    public FlowHttpClient(FlowSettings settings) {
        this.settings = settings;
        Timeout connect = Timeout.of(settings.httpTimeout());
        this.client = HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(new GuardedDnsResolver(settings::allowsHost))
                        .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(connect).build())
                        .setMaxConnTotal(50)
                        .setMaxConnPerRoute(10)
                        .build())
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .disableCookieManagement()
                .disableAuthCaching()
                .setUserAgent("agent-server-flows")
                .build();
    }

    public Response send(Request request) {
        URI uri = request.uri();
        Map<String, String> headers = new LinkedHashMap<>(request.headers());
        for (int hop = 0; ; hop++) {
            check(uri);
            Response response = once(request, uri, headers);
            if (!request.method().equals("GET") || !REDIRECTS.contains(response.status())) {
                return response;
            }
            String location = response.headers().get("location");
            if (location == null) {
                return response;
            }
            if (hop == MAX_REDIRECTS) {
                throw new NodeFailure("More than " + MAX_REDIRECTS + " redirects, last to " + location);
            }
            URI next;
            try {
                next = uri.resolve(location.strip());
            } catch (IllegalArgumentException e) {
                throw new NodeFailure("Invalid redirect location: " + location);
            }
            if (!sameOrigin(uri, next)) {
                headers.keySet().removeIf(name -> request.sensitiveHeaders().stream().anyMatch(name::equalsIgnoreCase));
            }
            uri = next;
        }
    }

    /** Scheme http or https, and an IP written in the URL checked here: the resolver is not asked for it. */
    void check(URI uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new NodeFailure("Only http and https URLs can be called, got '" + uri + "'");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new NodeFailure("The URL '" + uri + "' has no host");
        }
        String bare = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        if (settings.allowsHost(bare) || !(InetAddressUtils.isIPv4(bare) || InetAddressUtils.isIPv6(bare))) {
            return;
        }
        try {
            String reason = AddressGuard.blockedReason(InetAddress.getByName(bare));
            if (reason != null) {
                throw new NodeFailure(new BlockedDestinationException(bare, reason).getMessage());
            }
        } catch (UnknownHostException e) {
            throw new NodeFailure("Invalid IP address in the URL: " + bare);
        }
    }

    private Response once(Request request, URI uri, Map<String, String> headers) {
        HttpUriRequestBase http = new HttpUriRequestBase(request.method(), uri);
        headers.forEach(http::setHeader);
        if (request.body() != null) {
            http.setEntity(new ByteArrayEntity(request.body(), ContentType.parse(request.contentType())));
        }
        Timeout timeout = Timeout.of(request.timeout());
        http.setConfig(RequestConfig.custom().setResponseTimeout(timeout).setConnectionRequestTimeout(timeout).build());
        ScheduledFuture<?> abort = timer.schedule(http::cancel, request.timeout().toMillis(), TimeUnit.MILLISECONDS);
        try {
            return client.execute(http, response -> {
                Map<String, String> out = new LinkedHashMap<>();
                for (Header h : response.getHeaders()) {
                    out.merge(h.getName().toLowerCase(Locale.ROOT), h.getValue(), (a, b) -> a + ", " + b);
                }
                HttpEntity entity = response.getEntity();
                byte[] body = entity == null ? new byte[0] : read(entity);
                return new Response(response.getCode(), out, body, entity == null ? null : entity.getContentType(), uri);
            });
        } catch (NodeFailure e) {
            throw e;
        } catch (IOException e) {
            throw failure(e, uri, request.timeout(), http.isCancelled());
        } finally {
            abort.cancel(false);
        }
    }

    private byte[] read(HttpEntity entity) throws IOException {
        long max = settings.httpMaxBytes();
        if (entity.getContentLength() > max) {
            throw new NodeFailure("The response has " + entity.getContentLength() + " bytes, over the limit of " + max
                    + " (AGENT_FLOWS_HTTP_MAX_BYTES)");
        }
        try (InputStream in = entity.getContent()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size() + n > max) {
                    throw new NodeFailure("The response passed the limit of " + max + " bytes (AGENT_FLOWS_HTTP_MAX_BYTES)");
                }
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static NodeFailure failure(IOException e, URI uri, Duration timeout, boolean cancelled) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof BlockedDestinationException blocked) {
                return new NodeFailure(blocked.getMessage());
            }
        }
        String host = uri.getHost();
        if (cancelled || e instanceof SocketTimeoutException || e.getCause() instanceof SocketTimeoutException) {
            return new NodeFailure("The request to " + host + " passed its timeout of " + format(timeout), e);
        }
        if (e instanceof UnknownHostException) {
            return new NodeFailure("Unknown host " + host, e);
        }
        if (e instanceof ConnectException) {
            return new NodeFailure("Could not connect to " + host + ": " + e.getMessage(), e);
        }
        return new NodeFailure("The request to " + host + " failed: " + Objects.requireNonNullElse(e.getMessage(), e.getClass().getSimpleName()), e);
    }

    private static String format(Duration d) {
        return d.toMillis() % 1000 == 0 ? d.toSeconds() + "s" : d.toMillis() + "ms";
    }

    private static boolean sameOrigin(URI a, URI b) {
        return Objects.equals(a.getScheme(), b.getScheme()) && Objects.equals(a.getHost(), b.getHost()) && port(a) == port(b);
    }

    private static int port(URI u) {
        return u.getPort() != -1 ? u.getPort() : "https".equalsIgnoreCase(u.getScheme()) ? 443 : 80;
    }

    @Override
    public void close() throws IOException {
        timer.shutdownNow();
        client.close();
    }
}
