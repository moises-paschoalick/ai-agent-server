package ai.agent.mcp;

import ai.agent.mcp.McpClients.Endpoint;
import ai.agent.support.FakeMcp;
import dev.langchain4j.http.client.HttpClientBuilderLoader;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class McpClientsTest {

    private static final String ARGUMENTS = "{\"query\":\"shoes\"}";

    private final FakeMcp server = new FakeMcp();
    private McpClients clients = clients(List.of("127.0.0.1"), SystemDefaultDnsResolver.INSTANCE, Duration.ofSeconds(30));

    @AfterEach
    void close() throws Exception {
        clients.close();
        server.close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readsTheToolsAndCallsOne(boolean sse) {
        server.sse = sse;

        assertThat(clients.tools(endpoint())).extracting(McpTool::name, McpTool::description, McpTool::readOnly, McpTool::available)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("search", "Searches the catalog.", true, true),
                        org.assertj.core.groups.Tuple.tuple("remove", "Removes an item.", false, true));
        assertThat(call()).isEqualTo(new McpClients.Result("echo " + ARGUMENTS, false));
    }

    @Test
    void theNextCallUsesTheSameConnection() {
        call();
        call();

        assertThat(server.calls).hasSize(2);
        assertThat(server.methods).filteredOn("initialize"::equals).hasSize(1);

        clients.forget("mcps_1");
        call();
        assertThat(server.methods).filteredOn("initialize"::equals).hasSize(2);
    }

    @Test
    void anExpiredSessionIsOpenedAgainAndTheToolRunsOnce() {
        call();
        server.expireSession = true;

        assertThat(call().error()).isFalse();
        assertThat(server.calls).hasSize(2);
    }

    @Test
    void whatTheToolSaysOfItsOwnFailureComesBack() {
        server.toolError = true;
        server.content = List.of(Map.of("type", "text", "text", "The query is too short."));

        assertThat(call()).isEqualTo(new McpClients.Result("The query is too short.", true));
    }

    @Test
    void whatIsNotTextIsLeftOut() {
        server.content = List.of(Map.of("type", "text", "text", "A shoe:"), Map.of("type", "image", "data", "AAAA", "mimeType", "image/png"));

        assertThat(call().text()).isEqualTo("A shoe:\n[image omitted]");
    }

    @Test
    void aSlowCallTimesOutAndIsNotRepeated() throws Exception {
        clients.close();
        clients = clients(List.of("127.0.0.1"), SystemDefaultDnsResolver.INSTANCE, Duration.ofSeconds(1));
        server.callDelayMs = 3_000;

        assertThat(failure(endpoint()).code()).isEqualTo(McpFailure.TIMEOUT);
        Thread.sleep(3_000);
        assertThat(server.calls).hasSize(1);
        assertThat(server.methods).contains("notifications/cancelled");
    }

    @Test
    void stoppingEndsTheWaitAndTellsTheServer() throws Exception {
        server.callDelayMs = 5_000;
        AtomicBoolean cancelled = new AtomicBoolean();
        CompletableFuture<Long> ended = CompletableFuture.supplyAsync(() -> {
            McpFailure failure = catchThrowableOfType(McpFailure.class, () -> clients.call(endpoint(), "search", ARGUMENTS, cancelled::get));
            assertThat(failure.code()).isEqualTo(McpFailure.CANCELLED);
            return System.nanoTime();
        });
        while (server.calls.isEmpty()) {
            Thread.sleep(20);
        }
        long asked = System.nanoTime();
        cancelled.set(true);

        assertThat(Duration.ofNanos(ended.get() - asked)).isLessThan(Duration.ofSeconds(2));
        for (int i = 0; i < 50 && !server.methods.contains("notifications/cancelled"); i++) {
            Thread.sleep(20);
        }
        assertThat(server.methods).contains("notifications/cancelled");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void anAnswerAboveTheLimitIsCut(boolean sse) {
        server.sse = sse;
        server.content = List.of(Map.of("type", "text", "text", "x".repeat(McpClients.MAX_RESPONSE + 10)));

        assertThat(failure(endpoint()).code()).isEqualTo(McpFailure.TOO_LARGE);
    }

    @Test
    void aRefusedCredentialIsNotRepeatedInTheError() {
        server.token = "right-token-123";

        McpFailure failure = failure(new Endpoint("mcps_1", server.url(), Map.of("Authorization", "Bearer wrong-token-123")));

        assertThat(failure.code()).isEqualTo(McpFailure.UNAUTHORIZED);
        assertThat(failure.getMessage()).doesNotContain("wrong-token");
        assertThat(new Endpoint("mcps_1", server.url(), Map.of("Authorization", "Bearer wrong-token-123")).toString()).doesNotContain("wrong");
    }

    @Test
    void aRedirectIsNotFollowed() {
        try (FakeMcp other = new FakeMcp()) {
            server.status = 307;
            server.location = other.url().toString();

            assertThat(failure(new Endpoint("mcps_1", server.url(), Map.of("Authorization", "Bearer secret-token"))).getMessage())
                    .contains("redirects are not followed");
            assertThat(other.methods).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://127.0.0.1/mcp", "https://169.254.169.254/mcp", "https://10.0.0.5/mcp", "https://[::1]/mcp",
            "https://[::ffff:10.0.0.5]/mcp", "http://example.com/mcp", "https://2130706433/mcp", "https://localhost/mcp"})
    void internalAddressesAndPlainHttpAreRefused(String url) throws Exception {
        clients.close();
        clients = clients(List.of(), SystemDefaultDnsResolver.INSTANCE, Duration.ofSeconds(30));

        assertThat(failure(new Endpoint("mcps_1", URI.create(url), Map.of())).code()).isEqualTo(McpFailure.BLOCKED);
    }

    /** https to a port with no TLS: a connection would reach the server and fail, so no connection means it was stopped before. */
    @Test
    void aNameThatStartsToPointInsideIsRefusedOnTheNextConnection() throws Exception {
        clients.close();
        AtomicReference<String> address = new AtomicReference<>("203.0.113.7");
        clients = clients(List.of(), dns(address), Duration.ofSeconds(2));
        URI url = URI.create("https://shop.example:" + server.port() + "/mcp");
        assertThat(failure(new Endpoint("mcps_1", url, Map.of())).code()).isNotEqualTo(McpFailure.BLOCKED);

        address.set("127.0.0.1");

        McpFailure failure = failure(new Endpoint("mcps_1", url, Map.of()));
        assertThat(failure.code()).isEqualTo(McpFailure.BLOCKED);
        assertThat(failure.getMessage()).contains("shop.example", "AGENT_MCP_ALLOWED_HOSTS").doesNotContain("FLOWS");
        assertThat(server.methods).isEmpty();
    }

    @Test
    void anAllowedNameMayBeInternal() throws Exception {
        clients.close();
        clients = clients(List.of("shop.internal"), dns(new AtomicReference<>("127.0.0.1")), Duration.ofSeconds(30));

        assertThat(clients.call(new Endpoint("mcps_1", server.url("shop.internal"), Map.of()), "search", ARGUMENTS, () -> false).error()).isFalse();
    }

    @Test
    void schemasKeepReferencesUnionsAndNullableTypes() {
        Map<String, Object> schema = Map.of("type", "object",
                "properties", Map.of(
                        "filter", Map.of("$ref", "#/$defs/Filter"),
                        "size", Map.of("type", List.of("integer", "null")),
                        "color", Map.of("anyOf", List.of(Map.of("type", "string"), Map.of("type", "null")))),
                "$defs", Map.of("Filter", Map.of("type", "object", "properties", Map.of("brand", Map.of("type", "string")))));
        server.tools.clear();
        server.tool("find", "Finds.", true, schema);
        server.tool("files/read", "Reads.", true);

        List<McpTool> tools = clients.tools(endpoint());

        assertThat(tools.getFirst().available()).isTrue();
        assertThat(tools.getFirst().parameters().toString()).contains("Filter", "brand", "anyOf", "null");
        assertThat(McpClients.specification("shop__find", tools.getFirst()).parameters().properties()).containsKeys("filter", "size", "color");
        assertThat(tools.get(1).available()).isFalse();
    }

    @Test
    void theModelsKeepTheirHttpClient() {
        assertThat(HttpClientBuilderLoader.loadHttpClientBuilder().getClass().getSimpleName()).isEqualTo("JdkHttpClientBuilder");
        assertThat(HttpClientBuilderLoader.loadHttpClientBuilder().build().getClass().getSimpleName()).isEqualTo("JdkHttpClient");
    }

    private McpClients.Result call() {
        return clients.call(endpoint(), "search", ARGUMENTS, () -> false);
    }

    private McpFailure failure(Endpoint endpoint) {
        return catchThrowableOfType(McpFailure.class, () -> clients.call(endpoint, "search", ARGUMENTS, () -> false));
    }

    private Endpoint endpoint() {
        return new Endpoint("mcps_1", server.url(), Map.of());
    }

    private static McpClients clients(List<String> allowed, DnsResolver dns, Duration timeout) {
        return new McpClients(new McpSettings(true, allowed), dns, timeout);
    }

    private static DnsResolver dns(AtomicReference<String> address) {
        return new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                return new InetAddress[]{InetAddress.getByName(address.get())};
            }

            @Override
            public String resolveCanonicalHostname(String host) {
                return host;
            }
        };
    }
}
