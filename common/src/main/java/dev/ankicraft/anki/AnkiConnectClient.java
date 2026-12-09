package dev.ankicraft.anki;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.ankicraft.anki.AnkiException.Kind;
import dev.ankicraft.anki.model.DeckStats;
import dev.ankicraft.anki.model.ReviewCard;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * {@link AnkiClient} over AnkiConnect's HTTP API: one JSON POST per action, answered with
 * {@code {"result": ..., "error": null | "message"}}.
 */
public final class AnkiConnectClient implements AnkiClient {
    /** The AnkiConnect API version this client speaks, and the oldest it accepts. */
    public static final int API_VERSION = 6;

    private final URI uri;
    private final String apiKey;
    private final Duration timeout;
    private final HttpClient http;

    public AnkiConnectClient(String host, int port, String apiKey, Duration timeout) {
        this.uri = URI.create("http://" + host + ":" + port + "/");
        this.apiKey = apiKey == null ? "" : apiKey;
        this.timeout = timeout;
        // HTTP/1.1 only: over plain HTTP the default client offers an h2c upgrade, which
        // AnkiConnect's small server doesn't need.
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(timeout)
                .build();
    }

    @Override
    public String address() {
        return uri.getHost() + ":" + uri.getPort();
    }

    @Override
    public CompletableFuture<Integer> version() {
        return call("version", null, JsonElement::getAsInt);
    }

    @Override
    public CompletableFuture<Integer> checkVersion() {
        return version().thenApply(v -> {
            if (v < API_VERSION) {
                throw new AnkiException(Kind.BAD_VERSION, String.valueOf(v));
            }
            return v;
        });
    }

    @Override
    public CompletableFuture<Map<String, Long>> deckNamesAndIds() {
        return call("deckNamesAndIds", null, result -> {
            Map<String, Long> decks = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : result.getAsJsonObject().entrySet()) {
                decks.put(e.getKey(), e.getValue().getAsLong());
            }
            return decks;
        });
    }

    @Override
    public CompletableFuture<List<DeckStats>> deckStats(Collection<String> deckNames) {
        JsonObject params = new JsonObject();
        JsonArray decks = new JsonArray();
        deckNames.forEach(decks::add);
        params.add("decks", decks);
        return call("getDeckStats", params, result -> {
            List<DeckStats> stats = new ArrayList<>();
            for (Map.Entry<String, JsonElement> e : result.getAsJsonObject().entrySet()) {
                JsonObject s = e.getValue().getAsJsonObject();
                stats.add(new DeckStats(
                        s.get("deck_id").getAsLong(),
                        s.get("name").getAsString(),
                        s.get("new_count").getAsInt(),
                        s.get("learn_count").getAsInt(),
                        s.get("review_count").getAsInt(),
                        s.get("total_in_deck").getAsInt()));
            }
            return stats;
        });
    }

    @Override
    public CompletableFuture<Boolean> guiDeckReview(String deckName) {
        JsonObject params = new JsonObject();
        params.addProperty("name", deckName);
        return call("guiDeckReview", params, AnkiConnectClient::asBoolean);
    }

    @Override
    public CompletableFuture<Optional<ReviewCard>> guiCurrentCard() {
        return call("guiCurrentCard", null, result -> {
            if (result.isJsonNull()) {
                return Optional.empty();
            }
            JsonObject c = result.getAsJsonObject();
            List<Integer> buttons = new ArrayList<>();
            if (c.has("buttons") && c.get("buttons").isJsonArray()) {
                c.getAsJsonArray("buttons").forEach(b -> buttons.add(b.getAsInt()));
            }
            List<String> nextReviews = new ArrayList<>();
            if (c.has("nextReviews") && c.get("nextReviews").isJsonArray()) {
                c.getAsJsonArray("nextReviews").forEach(r -> nextReviews.add(r.getAsString()));
            }
            return Optional.of(new ReviewCard(
                    c.get("cardId").getAsLong(),
                    string(c, "deckName"),
                    string(c, "modelName"),
                    string(c, "question"),
                    string(c, "answer"),
                    string(c, "css"),
                    buttons,
                    nextReviews));
        });
    }

    @Override
    public CompletableFuture<Boolean> guiStartCardTimer() {
        return call("guiStartCardTimer", null, AnkiConnectClient::asBoolean);
    }

    @Override
    public CompletableFuture<Boolean> guiPlayAudio() {
        return call("guiPlayAudio", null, AnkiConnectClient::asBoolean);
    }

    @Override
    public CompletableFuture<Boolean> guiShowAnswer() {
        return call("guiShowAnswer", null, AnkiConnectClient::asBoolean);
    }

    @Override
    public CompletableFuture<Boolean> guiAnswerCard(int ease) {
        if (ease < 1 || ease > 4) {
            throw new IllegalArgumentException("ease must be 1-4, was " + ease);
        }
        JsonObject params = new JsonObject();
        params.addProperty("ease", ease);
        return call("guiAnswerCard", params, AnkiConnectClient::asBoolean);
    }

    @Override
    public CompletableFuture<Boolean> guiUndo() {
        return call("guiUndo", null, AnkiConnectClient::asBoolean);
    }

    @Override
    public CompletableFuture<Integer> numCardsReviewedToday() {
        return call("getNumCardsReviewedToday", null, JsonElement::getAsInt);
    }

    @Override
    public CompletableFuture<Optional<byte[]>> retrieveMediaFile(String filename) {
        JsonObject params = new JsonObject();
        params.addProperty("filename", filename);
        return call("retrieveMediaFile", params, result -> {
            // AnkiConnect answers false when the file doesn't exist, else the file as base64.
            if (result.isJsonPrimitive() && result.getAsJsonPrimitive().isBoolean()) {
                return Optional.empty();
            }
            return Optional.of(java.util.Base64.getDecoder().decode(result.getAsString()));
        });
    }

    /** Sends one action and converts its result; a result of the wrong shape is a BAD_RESPONSE. */
    private <T> CompletableFuture<T> call(String action, JsonObject params, Function<JsonElement, T> convert) {
        JsonObject body = new JsonObject();
        body.addProperty("action", action);
        body.addProperty("version", API_VERSION);
        if (params != null) {
            body.add("params", params);
        }
        if (!apiKey.isEmpty()) {
            body.addProperty("key", apiKey);
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .handle((response, error) -> {
                    if (error != null) {
                        throw AnkiException.fromTransport(error);
                    }
                    JsonElement result = result(action, response);
                    try {
                        return convert.apply(result);
                    } catch (RuntimeException e) { // wrong JSON types or missing fields
                        throw new AnkiException(Kind.BAD_RESPONSE,
                                "unexpected result for " + action + ": " + result, e);
                    }
                });
    }

    /** The {@code result} of an AnkiConnect reply, or the matching AnkiException. */
    private static JsonElement result(String action, HttpResponse<String> response) {
        if (response.statusCode() != 200) {
            throw new AnkiException(Kind.BAD_RESPONSE, "HTTP " + response.statusCode() + " for " + action);
        }
        JsonObject reply;
        try {
            JsonElement parsed = JsonParser.parseString(response.body());
            if (!parsed.isJsonObject()) {
                throw new JsonParseException("not an object");
            }
            reply = parsed.getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            throw new AnkiException(Kind.BAD_RESPONSE, "not an AnkiConnect reply", e);
        }
        if (!reply.has("result") || !reply.has("error")) {
            throw new AnkiException(Kind.BAD_RESPONSE, "not an AnkiConnect reply");
        }
        JsonElement error = reply.get("error");
        if (!error.isJsonNull()) {
            String message = error.isJsonPrimitive() ? error.getAsString() : error.toString();
            Kind kind = message.toLowerCase(Locale.ROOT).contains("api key") ? Kind.API_KEY : Kind.API_ERROR;
            throw new AnkiException(kind, message);
        }
        return reply.get("result");
    }

    private static boolean asBoolean(JsonElement result) {
        return !result.isJsonNull() && result.getAsBoolean();
    }

    private static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }
}
