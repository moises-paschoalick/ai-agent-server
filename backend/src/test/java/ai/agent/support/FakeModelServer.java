package ai.agent.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

/** A model provider over real HTTP on this machine: answers the queued replies in order and keeps every request body. */
public class FakeModelServer implements AutoCloseable {

    @FunctionalInterface
    public interface Reply {
        void send(HttpExchange exchange) throws IOException, InterruptedException;
    }

    private final HttpServer server;
    private final Queue<Reply> replies = new ConcurrentLinkedQueue<>();
    private final List<String> bodies = new CopyOnWriteArrayList<>();
    private final CountDownLatch closed = new CountDownLatch(1);
    /** Counted down when a reply that never ends sees its client close the connection. */
    private final CountDownLatch disconnected = new CountDownLatch(1);

    public FakeModelServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try (exchange) {
                Reply reply = replies.poll();
                if (reply == null) {
                    exchange.sendResponseHeaders(500, -1);
                } else {
                    reply.send(exchange);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    public List<String> bodies() {
        return bodies;
    }

    public CountDownLatch disconnected() {
        return disconnected;
    }

    public FakeModelServer reply(Reply reply) {
        replies.add(reply);
        return this;
    }

    public FakeModelServer status(int status) {
        return reply(exchange -> {
            byte[] body = "{\"error\":{\"message\":\"failed\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        });
    }

    /** The events of one stream, each as sent by the provider (with its "event:" and "data:" lines). */
    public FakeModelServer events(String... events) {
        return reply(exchange -> {
            OutputStream out = open(exchange);
            for (String event : events) {
                send(out, event);
            }
        });
    }

    /** Accepts the call and sends nothing, not even the headers, until this server is closed. */
    public FakeModelServer silence() {
        return reply(exchange -> closed.await());
    }

    /** Sends the headers and the events, then nothing more. */
    public FakeModelServer stall(String... events) {
        return reply(exchange -> {
            OutputStream out = open(exchange);
            for (String event : events) {
                send(out, event);
            }
            closed.await();
        });
    }

    /** Repeats the event until the client closes the connection. */
    public FakeModelServer endless(String event) {
        return reply(exchange -> {
            OutputStream out = open(exchange);
            try {
                while (closed.getCount() > 0) {
                    send(out, event);
                    Thread.sleep(20);
                }
            } catch (IOException e) {
                disconnected.countDown();
            }
        });
    }

    private static OutputStream open(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
        exchange.sendResponseHeaders(200, 0);
        exchange.getResponseBody().flush();
        return exchange.getResponseBody();
    }

    private static void send(OutputStream out, String event) throws IOException {
        out.write((event + "\n\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /** One piece of text as the OpenAI API sends it; {@code finish} null while there is more. */
    public static String openAiText(String text, String finish) {
        return "data: {\"id\":\"c1\",\"object\":\"chat.completion.chunk\",\"model\":\"m\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\""
                + text + "\"},\"finish_reason\":" + (finish == null ? "null" : "\"" + finish + "\"") + "}]}";
    }

    public static final String OPENAI_DONE = "data: [DONE]";

    @Override
    public void close() {
        closed.countDown();
        server.stop(0);
    }
}
