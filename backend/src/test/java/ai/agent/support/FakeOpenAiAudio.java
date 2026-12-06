package ai.agent.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** The two audio routes of the OpenAI API, for tests: a fixed transcription and a fixed MP3. */
public class FakeOpenAiAudio implements AutoCloseable {

    public static final String KEY = "sk-chave-de-teste";
    public static final String MP3 = "mp3-falso";

    public record Call(String route, String authorization, String body) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpServer server;
    public final List<Call> calls = new CopyOnWriteArrayList<>();
    public volatile String transcription;
    /** HTTP status of every answer until the next reset. */
    public volatile int status;
    /** Answers wait for it, when set. */
    public volatile CountDownLatch release;

    public FakeOpenAiAudio() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/v1/audio/", this::handle);
        server.start();
        reset();
    }

    public String url() {
        return "http://localhost:" + server.getAddress().getPort() + "/v1";
    }

    public void reset() {
        calls.clear();
        transcription = "que horas fecha?";
        status = 200;
        release = null;
    }

    public long count(String route) {
        return calls.stream().filter(c -> c.route().equals(route)).count();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String route = exchange.getRequestURI().getPath().replaceAll(".*/", "");
        calls.add(new Call(route, exchange.getRequestHeaders().getFirst("Authorization"),
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
        CountDownLatch wait = release;
        try {
            if (wait != null) {
                wait.await(10, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        boolean speech = route.equals("speech") && status == 200;
        String body = status != 200 ? "{\"error\":{\"message\":\"Problem with " + KEY + "\"}}"
                : speech ? MP3 : "{\"text\":" + JSON.writeValueAsString(transcription) + "}";
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", speech ? "audio/mpeg" : "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
