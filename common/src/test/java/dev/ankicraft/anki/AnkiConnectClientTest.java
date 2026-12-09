package dev.ankicraft.anki;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import dev.ankicraft.anki.AnkiException.Kind;
import dev.ankicraft.anki.model.DeckStats;
import dev.ankicraft.anki.model.ReviewCard;
import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AnkiConnectClientTest {
    private FakeAnkiConnect anki;
    private AnkiConnectClient client;

    @BeforeEach
    void start() throws IOException {
        anki = new FakeAnkiConnect();
        client = clientFor(anki.port(), "");
    }

    @AfterEach
    void stop() {
        anki.close();
    }

    private static AnkiConnectClient clientFor(int port, String apiKey) {
        return new AnkiConnectClient("127.0.0.1", port, apiKey, Duration.ofMillis(1500));
    }

    private static <T> T await(CompletableFuture<T> future) throws Exception {
        return future.get(10, TimeUnit.SECONDS);
    }

    /** Waits for the future to fail and returns its AnkiException. */
    private static AnkiException failure(CompletableFuture<?> future) {
        CompletionException e = assertThrows(CompletionException.class,
                () -> future.orTimeout(10, TimeUnit.SECONDS).join());
        return AnkiException.unwrap(e);
    }

    @Test
    void sendsActionVersionAndParams() throws Exception {
        anki.result("guiAnswerCard", "true");

        assertTrue(await(client.guiAnswerCard(3)));

        JsonObject request = anki.lastRequest();
        assertEquals("guiAnswerCard", request.get("action").getAsString());
        assertEquals(6, request.get("version").getAsInt());
        assertEquals(3, request.getAsJsonObject("params").get("ease").getAsInt());
        assertFalse(request.has("key"), "no key is sent when none is configured");
    }

    @Test
    void undoesAndCountsReviewsToday() throws Exception {
        anki.result("guiUndo", "true");
        assertTrue(await(client.guiUndo()));
        assertEquals("guiUndo", anki.lastRequest().get("action").getAsString());

        anki.result("getNumCardsReviewedToday", "42");
        assertEquals(42, await(client.numCardsReviewedToday()));
        assertEquals("getNumCardsReviewedToday", anki.lastRequest().get("action").getAsString());
    }

    @Test
    void retrievesMediaFilesAsBytes() throws Exception {
        anki.result("retrieveMediaFile", "\"aGk=\""); // "hi"
        assertArrayEquals("hi".getBytes(), await(client.retrieveMediaFile("cat.jpg")).orElseThrow());
        assertEquals("cat.jpg", anki.lastRequest().getAsJsonObject("params").get("filename").getAsString());

        anki.result("retrieveMediaFile", "false");
        assertTrue(await(client.retrieveMediaFile("missing.jpg")).isEmpty());
    }

    @Test
    void sendsTheApiKeyWhenConfigured() throws Exception {
        anki.result("version", "6");

        await(clientFor(anki.port(), "secret").version());

        assertEquals("secret", anki.lastRequest().get("key").getAsString());
    }

    @Test
    void omitsParamsForActionsWithout() throws Exception {
        anki.result("version", "6");

        assertEquals(6, await(client.version()));
        assertFalse(anki.lastRequest().has("params"));
    }

    @Test
    void checkVersionAcceptsSixAndNewer() throws Exception {
        anki.result("version", "6");
        assertEquals(6, await(client.checkVersion()));

        anki.result("version", "7");
        assertEquals(7, await(client.checkVersion()));
    }

    @Test
    void checkVersionRejectsOlderVersions() {
        anki.result("version", "5");

        AnkiException e = failure(client.checkVersion());

        assertEquals(Kind.BAD_VERSION, e.kind());
        assertEquals("5", e.detail());
    }

    @Test
    void parsesDeckNamesAndIds() throws Exception {
        anki.result("deckNamesAndIds", "{\"Default\": 1, \"Japanese::Vocab\": 1651445861967}");

        Map<String, Long> decks = await(client.deckNamesAndIds());

        assertEquals(Map.of("Default", 1L, "Japanese::Vocab", 1651445861967L), decks);
        assertEquals(List.of("Default", "Japanese::Vocab"), List.copyOf(decks.keySet()), "keeps Anki's order");
    }

    @Test
    void parsesDeckStats() throws Exception {
        anki.result("getDeckStats", """
                {"1651445861967": {"deck_id": 1651445861967, "name": "Japanese::Vocab",
                  "new_count": 20, "learn_count": 3, "review_count": 40, "total_in_deck": 1500}}""");

        List<DeckStats> stats = await(client.deckStats(List.of("Japanese::Vocab")));

        assertEquals(List.of(new DeckStats(1651445861967L, "Japanese::Vocab", 20, 3, 40, 1500)), stats);
        assertEquals(63, stats.get(0).dueToday());
        assertEquals("Japanese::Vocab",
                anki.lastRequest().getAsJsonObject("params").getAsJsonArray("decks").get(0).getAsString());
    }

    @Test
    void parsesTheCurrentCard() throws Exception {
        anki.result("guiCurrentCard", """
                {"answer": "食べる<hr id=answer>to eat", "question": "食べる", "deckName": "Japanese::Vocab",
                 "modelName": "Basic", "fieldOrder": 0, "fields": {}, "template": "Card 1",
                 "cardId": 1498938915662, "buttons": [1, 2, 3, 4],
                 "nextReviews": ["<1m", "<6m", "<10m", "4d"], "css": ".card { color: black; }"}""");

        ReviewCard card = await(client.guiCurrentCard()).orElseThrow();

        assertEquals(1498938915662L, card.cardId());
        assertEquals("Japanese::Vocab", card.deckName());
        assertEquals("食べる", card.question());
        assertEquals("食べる<hr id=answer>to eat", card.answer());
        assertEquals(List.of(1, 2, 3, 4), card.buttons());
        assertEquals("<10m", card.intervalFor(3));
        assertEquals(".card { color: black; }", card.css());
    }

    @Test
    void currentCardIsEmptyWhenNotReviewing() throws Exception {
        anki.result("guiCurrentCard", "null");

        assertEquals(Optional.empty(), await(client.guiCurrentCard()));
    }

    @Test
    void currentCardToleratesMissingOptionalFields() throws Exception {
        anki.result("guiCurrentCard", "{\"cardId\": 5, \"question\": \"Q\", \"answer\": \"A\"}");

        ReviewCard card = await(client.guiCurrentCard()).orElseThrow();

        assertEquals("", card.css());
        assertEquals(List.of(), card.buttons());
        assertEquals("", card.intervalFor(3));
    }

    @Test
    void sendsTheDeckNameToGuiDeckReview() throws Exception {
        anki.result("guiDeckReview", "true");

        assertTrue(await(client.guiDeckReview("Japanese::Vocab")));
        assertEquals("Japanese::Vocab", anki.lastRequest().getAsJsonObject("params").get("name").getAsString());
    }

    @Test
    void rejectsEaseOutsideOneToFour() {
        assertThrows(IllegalArgumentException.class, () -> client.guiAnswerCard(0));
        assertThrows(IllegalArgumentException.class, () -> client.guiAnswerCard(5));
        assertTrue(anki.requests().isEmpty());
    }

    @Test
    void reportsAnkiConnectErrors() {
        anki.error("guiShowAnswer", "Gui review is not currently active.");

        AnkiException e = failure(client.guiShowAnswer());

        assertEquals(Kind.API_ERROR, e.kind());
        assertEquals("Gui review is not currently active.", e.detail());
    }

    @Test
    void recognisesApiKeyErrors() {
        anki.error("version", "valid api key must be provided");

        assertEquals(Kind.API_KEY, failure(client.version()).kind());
    }

    @Test
    void reportsNotRunningWhenNothingListens() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        assertEquals(Kind.NOT_RUNNING, failure(clientFor(closedPort, "").version()).kind());
    }

    @Test
    void reportsTimeouts() {
        anki.result("version", "6").delay(3000);

        assertEquals(Kind.TIMEOUT, failure(client.version()).kind());
    }

    @Test
    void reportsBadResponseForSomethingElseOnThePort() {
        anki.raw("version", "<html>not anki</html>");
        assertEquals(Kind.BAD_RESPONSE, failure(client.version()).kind());

        anki.raw("version", "{\"hello\": 1}");
        assertEquals(Kind.BAD_RESPONSE, failure(client.version()).kind());
    }

    @Test
    void reportsBadResponseForHttpErrors() {
        anki.result("version", "6").status(500);

        assertEquals(Kind.BAD_RESPONSE, failure(client.version()).kind());
    }

    @Test
    void reportsBadResponseForResultsOfTheWrongShape() {
        anki.result("deckNamesAndIds", "[\"Default\"]");

        assertEquals(Kind.BAD_RESPONSE, failure(client.deckNamesAndIds()).kind());
    }

    @Test
    void addressIsHostAndPort() {
        assertEquals("127.0.0.1:" + anki.port(), client.address());
    }
}
