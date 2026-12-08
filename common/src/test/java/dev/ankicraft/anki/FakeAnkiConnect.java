package dev.ankicraft.anki;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A stand-in for AnkiConnect on a free local port: replies to each action with a canned body,
 * and records every request so tests can check what was sent.
 */
final class FakeAnkiConnect implements AutoCloseable {
    private final HttpServer server;
    private final Map<String, String> replies = new ConcurrentHashMap<>();
    private final List<JsonObject> requests = new CopyOnWriteArrayList<>();
    private volatile long delayMs;
    private volatile int status = 200;

    FakeAnkiConnect() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            JsonObject request = JsonParser.parseString(body).getAsJsonObject();
            requests.add(request);
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            String action = request.get("action").getAsString();
            byte[] reply = replies.getOrDefault(action, "{\"result\": null, \"error\": \"unsupported action\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, reply.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(reply);
            } catch (IOException ignored) {
                // the client gave up (timeout test)
            }
        });
        server.start();
    }

    /** Replies {@code {"result": <resultJson>, "error": null}} to the action. */
    FakeAnkiConnect result(String action, String resultJson) {
        replies.put(action, "{\"result\": " + resultJson + ", \"error\": null}");
        return this;
    }

    /** Replies {@code {"result": null, "error": "<message>"}} to the action. */
    FakeAnkiConnect error(String action, String message) {
        replies.put(action, "{\"result\": null, \"error\": \"" + message + "\"}");
        return this;
    }

    /** Replies with this exact body, AnkiConnect-shaped or not. */
    FakeAnkiConnect raw(String action, String body) {
        replies.put(action, body);
        return this;
    }

    FakeAnkiConnect delay(long ms) {
        delayMs = ms;
        return this;
    }

    FakeAnkiConnect status(int code) {
        status = code;
        return this;
    }

    int port() {
        return server.getAddress().getPort();
    }

    List<JsonObject> requests() {
        return requests;
    }

    JsonObject lastRequest() {
        return requests.get(requests.size() - 1);
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
