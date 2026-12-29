package ai.agent.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.jayway.jsonpath.JsonPath;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** The calls of Apify the transcripts use, over HTTP. The runs end by themselves unless {@link #hold} is set. */
public class FakeApify implements AutoCloseable {

    public static final String TOKEN = "apify_api_test_0123456789";

    /** Bodies of the requests for a transcript, and ids of the runs that were stopped. */
    public final List<String> requests = new CopyOnWriteArrayList<>();
    public final List<String> aborted = new CopyOnWriteArrayList<>();
    public final List<String> paths = new CopyOnWriteArrayList<>();
    /** Answers of the next starts, as "status body"; then they work. */
    public final List<String> failures = new CopyOnWriteArrayList<>();
    /** Status of every other call, 0 to answer normally. */
    public volatile int readFailure;
    public volatile boolean hold;
    public volatile String runStatus;
    /** Languages of the caption; asking for another one gives none. */
    public volatile String language;
    public volatile String videoStatus;
    public volatile String title;
    public volatile String text;
    public volatile String rawItems;

    private final HttpServer server;
    private volatile int costReads;

    public FakeApify() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newCachedThreadPool(Thread.ofPlatform().daemon().factory()));
        server.createContext("/", this::handle);
        server.start();
        reset();
    }

    public final void reset() {
        requests.clear();
        aborted.clear();
        paths.clear();
        failures.clear();
        readFailure = 0;
        hold = false;
        runStatus = "SUCCEEDED";
        language = "pt";
        videoStatus = "ok";
        title = "Como escolher um sofá";
        text = "O sofá retrátil ocupa mais espaço.\n\nMeça a sala antes.";
        rawItems = null;
        costReads = 0;
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().toString();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        paths.add(path);
        if (!("Bearer " + TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            answer(exchange, 401, error("user-or-token-not-found"));
        } else if (path.startsWith("/v2/acts/")) {
            requests.add(body);
            if (!failures.isEmpty()) {
                String[] failure = failures.removeFirst().split(" ", 2);
                answer(exchange, Integer.parseInt(failure[0]), failure[1]);
            } else {
                answer(exchange, 201, run("run" + requests.size(), "READY", 0));
            }
        } else if (path.endsWith("/abort")) {
            String id = path.split("/")[3];
            aborted.add(id);
            answer(exchange, 200, run(id, "ABORTING", 0));
        } else if (readFailure != 0) {
            answer(exchange, readFailure, error("some-error"));
        } else if (path.startsWith("/v2/actor-runs/")) {
            // The cost comes only in the second read after the end, like the real one
            answer(exchange, 200, run(path.split("/")[3], hold ? "RUNNING" : runStatus, hold || costReads++ == 0 ? 0 : 0.00075));
        } else {
            answer(exchange, 200, rawItems != null ? rawItems : items(path));
        }
    }

    private String items(String path) {
        int request = Integer.parseInt(path.replaceAll(".*/datasets/run(\\d+)/.*", "$1"));
        List<String> asked = JsonPath.read(requests.get(request - 1), "$.languages");
        String status = asked.isEmpty() || asked.contains(language) ? videoStatus : "language_not_available";
        return "[{\"status\":\"" + status + "\",\"title\":\"" + title + "\",\"transcript\":"
                + ("ok".equals(status) ? "\"" + text.replace("\n", "\\n") + "\"" : "null") + "}]";
    }

    public static String error(String type) {
        return "{\"error\":{\"type\":\"" + type + "\",\"message\":\"resposta do serviço\"}}";
    }

    private static String run(String id, String status, double cost) {
        return "{\"data\":{\"id\":\"" + id + "\",\"defaultDatasetId\":\"" + id + "\",\"status\":\"" + status + "\",\"startedAt\":\""
                + java.time.Instant.now() + "\",\"usageTotalUsd\":" + java.math.BigDecimal.valueOf(cost).toPlainString() + "}}";
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
