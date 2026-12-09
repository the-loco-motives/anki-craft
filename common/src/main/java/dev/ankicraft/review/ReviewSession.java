package dev.ankicraft.review;

import dev.ankicraft.anki.AnkiClient;
import dev.ankicraft.anki.AnkiException;
import dev.ankicraft.anki.AnkiException.Kind;
import dev.ankicraft.anki.model.DeckStats;
import dev.ankicraft.anki.model.ReviewCard;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * One review session, driving Anki's own reviewer through AnkiConnect so Anki's scheduler decides
 * everything. The screen reads {@link #state()} and calls the actions; actions are ignored while a
 * request is in flight ({@link #busy()}) or when they don't fit the current state, so a double key
 * press can never answer two cards.
 *
 * <p>Every state change happens on {@code mainThread} (the game thread in game, the calling thread
 * in tests), and the listener runs there too.
 */
public final class ReviewSession {
    public sealed interface State permits Connecting, ChoosingDeck, Reviewing, Finished, Failed {}

    /** Checking the connection and loading decks, or opening a deck. */
    public record Connecting() implements State {}

    public record ChoosingDeck(List<DeckEntry> decks, String lastDeck) implements State {}

    /**
     * Showing a card. {@code counts} can be null when Anki didn't report them. {@code cardChanged}
     * is set when Anki had moved to another card (for example, the player answered in Anki itself),
     * so the screen can say why the card changed without an answer.
     */
    public record Reviewing(String deck, ReviewCard card, boolean answerShown, DeckStats counts,
                            boolean cardChanged) implements State {}

    /** Anki has nothing more to show in this deck today. */
    public record Finished(String deck) implements State {}

    public record Failed(AnkiException error) implements State {}

    private final AnkiClient client;
    private final Executor mainThread;
    private final Consumer<String> rememberDeck;
    private String lastDeck;
    private Runnable listener = () -> {};
    private State state = new Connecting();
    private Runnable retry;
    private boolean busy;
    private boolean closed;
    /** Answers given in this session that Anki can still undo. Updated on HTTP threads too. */
    private final AtomicInteger undoable = new AtomicInteger();

    /**
     * @param lastDeck     the deck to highlight in the picker (may be empty)
     * @param rememberDeck called with a deck's name when the player opens it, to save it
     */
    public ReviewSession(AnkiClient client, Executor mainThread, String lastDeck, Consumer<String> rememberDeck) {
        this.client = client;
        this.mainThread = mainThread;
        this.lastDeck = lastDeck == null ? "" : lastDeck;
        this.rememberDeck = rememberDeck;
        this.retry = this::start;
    }

    public State state() {
        return state;
    }

    public boolean busy() {
        return busy;
    }

    public void setListener(Runnable listener) {
        this.listener = listener;
    }

    /** Checks the connection and lists the decks. Also "pick another deck" after finishing one. */
    public void start() {
        startWith("");
    }

    /**
     * Like {@link #start}, but goes straight into {@code deck} when Anki has a deck by that name
     * (the player's default deck). Otherwise, or when {@code deck} is empty, it lists the decks.
     */
    public void startWith(String deck) {
        if (busy || closed) {
            return;
        }
        set(new Connecting());
        run(client.checkVersion()
                .thenCompose(version -> client.deckNamesAndIds())
                .thenCompose(decks -> !deck.isEmpty() && decks.containsKey(deck) ? review(deck)
                        : client.deckStats(decks.keySet())
                                .thenApply(stats -> new ChoosingDeck(DeckEntry.tree(stats), lastDeck))),
                () -> startWith(deck));
    }

    /** Opens a deck in Anki's reviewer and shows its first card. */
    public void openDeck(String deck) {
        if (busy || closed || !(state instanceof ChoosingDeck || state instanceof Finished || state instanceof Failed)) {
            return;
        }
        lastDeck = deck;
        rememberDeck.accept(deck);
        set(new Connecting());
        run(review(deck), () -> openDeck(deck));
    }

    private CompletableFuture<State> review(String deck) {
        return client.guiDeckReview(deck).thenCompose(opened -> {
            if (!opened) {
                throw new AnkiException(Kind.API_ERROR, "Anki couldn't open the deck \"" + deck + "\"");
            }
            return nextCard(deck, false);
        });
    }

    /** Reveals the answer, in Anki too so its reviewer stays in step. */
    public void showAnswer() {
        if (busy || closed || !(state instanceof Reviewing r) || r.answerShown()) {
            return;
        }
        run(client.guiShowAnswer().thenApply(shown -> {
            if (!shown) {
                throw new AnkiException(Kind.API_ERROR, "Anki isn't reviewing any more");
            }
            return (State) new Reviewing(r.deck(), r.card(), true, r.counts(), false);
        }), () -> reload(r.deck()));
    }

    /**
     * Answers the card: 1 = Again, 2 = Hard, 3 = Good, 4 = Easy. Before answering, it checks that
     * Anki still shows the same card, so the answer can't land on a different one.
     */
    public void answer(int ease) {
        if (busy || closed || !(state instanceof Reviewing r) || !r.answerShown() || !r.card().buttons().contains(ease)) {
            return;
        }
        String deck = r.deck();
        run(client.guiCurrentCard().thenCompose(current -> {
            if (current.isEmpty() || current.get().cardId() != r.card().cardId()) {
                return showCard(deck, current, true);
            }
            return client.guiAnswerCard(ease).thenCompose(answered -> {
                if (!answered) {
                    throw new AnkiException(Kind.API_ERROR, "Anki didn't accept the answer");
                }
                undoable.incrementAndGet();
                return nextCard(deck, false);
            });
        }), () -> reload(deck));
    }

    /**
     * Asks Anki to play the card's audio again. It changes nothing in the review, so it doesn't
     * make the session busy, and a failure is ignored (the card stays on screen either way).
     */
    public void replayAudio() {
        if (!closed && state instanceof Reviewing) {
            client.guiPlayAudio();
        }
    }

    /** Whether {@link #undo} would do something: a card was answered here, and nothing is in flight. */
    public boolean canUndo() {
        return !busy && !closed && undoable.get() > 0 && (state instanceof Reviewing || state instanceof Finished);
    }

    /** Takes back the last answer given in this session; Anki shows that card again. */
    public void undo() {
        if (!canUndo()) {
            return;
        }
        String deck = state instanceof Reviewing r ? r.deck() : ((Finished) state).deck();
        undoable.decrementAndGet();
        run(client.guiUndo().thenCompose(undone -> {
            if (!undone) {
                throw new AnkiException(Kind.API_ERROR, "Anki had nothing to undo");
            }
            return nextCard(deck, false);
        }), () -> reload(deck));
    }

    /** Tries the last failed step again. */
    public void retry() {
        if (!busy && !closed && state instanceof Failed) {
            retry.run();
        }
    }

    /** Stops listening; replies that arrive later are dropped. */
    public void close() {
        closed = true;
    }

    /** Shows whatever card Anki is on now (after an error). */
    private void reload(String deck) {
        if (busy || closed) {
            return;
        }
        set(new Connecting());
        run(nextCard(deck, false), () -> reload(deck));
    }

    private CompletableFuture<State> nextCard(String deck, boolean changed) {
        return client.guiCurrentCard().thenCompose(card -> showCard(deck, card, changed));
    }

    private CompletableFuture<State> showCard(String deck, Optional<ReviewCard> card, boolean changed) {
        if (card.isEmpty()) {
            return CompletableFuture.completedFuture(new Finished(deck));
        }
        return counts(deck).thenApply(counts -> new Reviewing(deck, card.get(), false, counts, changed));
    }

    /** The deck's due counts, or null if Anki doesn't report them; never fails the session. */
    private CompletableFuture<DeckStats> counts(String deck) {
        return client.deckStats(List.of(deck)).handle((stats, error) -> {
            if (error != null || stats == null) {
                return null;
            }
            return stats.stream().filter(s -> s.name().equals(deck)).findFirst()
                    .orElse(stats.isEmpty() ? null : stats.get(0));
        });
    }

    private void run(CompletableFuture<State> work, Runnable retryStep) {
        busy = true;
        retry = retryStep;
        listener.run();
        work.whenComplete((next, error) -> mainThread.execute(() -> {
            if (closed) {
                return;
            }
            busy = false;
            if (error != null) {
                set(new Failed(AnkiException.unwrap(error)));
                return;
            }
            set(next);
            if (next instanceof Reviewing r && !r.answerShown()) {
                // Anki started its timer when it showed the card; restart it now the player sees it.
                client.guiStartCardTimer();
            }
        }));
    }

    private void set(State next) {
        state = next;
        listener.run();
    }
}
