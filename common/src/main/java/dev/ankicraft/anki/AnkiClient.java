package dev.ankicraft.anki;

import dev.ankicraft.anki.model.DeckStats;
import dev.ankicraft.anki.model.ReviewCard;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * What the mod needs from Anki. Every call is asynchronous and never blocks the caller; a failed
 * future holds an {@link AnkiException} (wrapped, so pass errors through {@link AnkiException#unwrap}).
 * Results arrive on an HTTP thread: hand them to the game thread before touching game state.
 */
public interface AnkiClient {
    /** Where the client connects, for messages ("127.0.0.1:8765"). */
    String address();

    /** AnkiConnect's API version. */
    CompletableFuture<Integer> version();

    /** Like {@link #version()}, but fails with {@link AnkiException.Kind#BAD_VERSION} when it's too old. */
    CompletableFuture<Integer> checkVersion();

    /** Every deck's full name ("Japanese::Vocab") and id. */
    CompletableFuture<Map<String, Long>> deckNamesAndIds();

    /**
     * Due counts for the named decks. AnkiConnect leaves some decks out (an empty "Default" deck,
     * which Anki hides), so the list can be shorter than the names asked for.
     */
    CompletableFuture<List<DeckStats>> deckStats(Collection<String> deckNames);

    /** Opens Anki's reviewer on a deck. True when Anki switched to it. */
    CompletableFuture<Boolean> guiDeckReview(String deckName);

    /** The card the reviewer is showing; empty when Anki isn't reviewing (or the deck is done). */
    CompletableFuture<Optional<ReviewCard>> guiCurrentCard();

    /** Restarts Anki's answer timer for the current card, so its time stats match the game. */
    CompletableFuture<Boolean> guiStartCardTimer();

    /** Replays the audio on the side Anki's reviewer is showing, like pressing R in Anki. */
    CompletableFuture<Boolean> guiPlayAudio();

    /** Reveals the answer in Anki's reviewer, so its state matches the game's. */
    CompletableFuture<Boolean> guiShowAnswer();

    /** Answers the current card: 1 = Again, 2 = Hard, 3 = Good, 4 = Easy. */
    CompletableFuture<Boolean> guiAnswerCard(int ease);

    /**
     * Undoes Anki's last action, like Edit → Undo; after an answer, the reviewer shows that card
     * again. True when there was something to undo.
     */
    CompletableFuture<Boolean> guiUndo();

    /** How many cards were reviewed today, in Anki or anywhere else. Read-only. */
    CompletableFuture<Integer> numCardsReviewedToday();

    /** A file from Anki's media folder, or empty when there is no such file. Read-only. */
    CompletableFuture<Optional<byte[]>> retrieveMediaFile(String filename);
}
