package dev.ankicraft.review;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ankicraft.anki.AnkiClient;
import dev.ankicraft.anki.AnkiException;
import dev.ankicraft.anki.AnkiException.Kind;
import dev.ankicraft.anki.model.DeckStats;
import dev.ankicraft.anki.model.ReviewCard;
import dev.ankicraft.review.ReviewSession.ChoosingDeck;
import dev.ankicraft.review.ReviewSession.Failed;
import dev.ankicraft.review.ReviewSession.Finished;
import dev.ankicraft.review.ReviewSession.Reviewing;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReviewSessionTest {
    /** An in-memory Anki: a queue of due cards per deck and a reviewer that follows Anki's rules. */
    static final class FakeAnki implements AnkiClient {
        final Map<String, Deque<ReviewCard>> due = new LinkedHashMap<>();
        final List<String> answers = new ArrayList<>();
        final List<String> calls = new ArrayList<>();
        /** Answered cards, newest first, so guiUndo can put them back. */
        final Deque<ReviewCard> answered = new ArrayDeque<>();
        String reviewing;
        boolean answerShown;
        int version = 6;
        AnkiException failNext;
        boolean statsFail;
        /** When set, the next guiCurrentCard returns a future the test completes by hand. */
        CompletableFuture<Optional<ReviewCard>> heldCurrentCard;

        FakeAnki deck(String name, ReviewCard... cards) {
            due.put(name, new ArrayDeque<>(List.of(cards)));
            return this;
        }

        private <T> CompletableFuture<T> reply(String call, T value) {
            calls.add(call);
            if (failNext != null) {
                AnkiException e = failNext;
                failNext = null;
                return CompletableFuture.failedFuture(e);
            }
            return CompletableFuture.completedFuture(value);
        }

        @Override public String address() { return "fake"; }
        @Override public CompletableFuture<Integer> version() { return reply("version", version); }

        @Override
        public CompletableFuture<Integer> checkVersion() {
            if (version < 6) {
                return CompletableFuture.failedFuture(new AnkiException(Kind.BAD_VERSION, String.valueOf(version)));
            }
            return version();
        }

        @Override
        public CompletableFuture<Map<String, Long>> deckNamesAndIds() {
            Map<String, Long> ids = new LinkedHashMap<>();
            long id = 1;
            for (String name : due.keySet()) {
                ids.put(name, id++);
            }
            return reply("deckNamesAndIds", ids);
        }

        @Override
        public CompletableFuture<List<DeckStats>> deckStats(Collection<String> names) {
            if (statsFail) {
                calls.add("getDeckStats (failed)");
                return CompletableFuture.failedFuture(new AnkiException(Kind.API_ERROR, "stats unavailable"));
            }
            List<DeckStats> stats = new ArrayList<>();
            long id = 1;
            for (Map.Entry<String, Deque<ReviewCard>> e : due.entrySet()) {
                if (names.contains(e.getKey())) {
                    stats.add(new DeckStats(id, e.getKey(), 0, 0, e.getValue().size(), e.getValue().size()));
                }
                id++;
            }
            return reply("getDeckStats", stats);
        }

        @Override
        public CompletableFuture<Boolean> guiDeckReview(String name) {
            boolean exists = due.containsKey(name);
            if (exists) {
                reviewing = name;
                answerShown = false;
            }
            return reply("guiDeckReview " + name, exists);
        }

        @Override
        public CompletableFuture<Optional<ReviewCard>> guiCurrentCard() {
            Optional<ReviewCard> card = reviewing == null ? Optional.empty()
                    : Optional.ofNullable(due.get(reviewing).peek());
            if (heldCurrentCard != null) {
                calls.add("guiCurrentCard (held)");
                CompletableFuture<Optional<ReviewCard>> held = heldCurrentCard;
                heldCurrentCard = null;
                return held;
            }
            return reply("guiCurrentCard", card);
        }

        @Override public CompletableFuture<Boolean> guiStartCardTimer() { return reply("guiStartCardTimer", true); }

        @Override public CompletableFuture<Boolean> guiPlayAudio() { return reply("guiPlayAudio", reviewing != null); }

        @Override
        public CompletableFuture<Boolean> guiShowAnswer() {
            boolean ok = reviewing != null && !due.get(reviewing).isEmpty();
            answerShown |= ok;
            return reply("guiShowAnswer", ok);
        }

        @Override
        public CompletableFuture<Boolean> guiUndo() {
            if (answered.isEmpty()) {
                return reply("guiUndo", false);
            }
            ReviewCard card = answered.pop();
            due.get(reviewing).push(card);
            answers.add("undo " + card.cardId());
            answerShown = false;
            return reply("guiUndo", true);
        }

        @Override
        public CompletableFuture<Integer> numCardsReviewedToday() {
            return reply("getNumCardsReviewedToday", answers.size());
        }

        @Override
        public CompletableFuture<Optional<byte[]>> retrieveMediaFile(String filename) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        @Override
        public CompletableFuture<Boolean> guiAnswerCard(int ease) {
            if (reviewing == null || due.get(reviewing).isEmpty()) {
                return reply("guiAnswerCard " + ease, false);
            }
            ReviewCard card = due.get(reviewing).poll();
            answered.push(card);
            answers.add(card.cardId() + ":" + ease);
            answerShown = false;
            return reply("guiAnswerCard " + ease, true);
        }
    }

    static ReviewCard card(long id) {
        return new ReviewCard(id, "Deck", "Basic", "Q" + id, "A" + id, "", List.of(1, 2, 3, 4),
                List.of("<1m", "<6m", "<10m", "4d"));
    }

    private FakeAnki anki;
    private ReviewSession session;
    private final List<String> remembered = new ArrayList<>();
    private int changes;

    @BeforeEach
    void setUp() {
        anki = new FakeAnki().deck("Japanese", card(1), card(2)).deck("Japanese::Kanji", card(3)).deck("Default");
        session = new ReviewSession(anki, Runnable::run, "Japanese", remembered::add);
        session.setListener(() -> changes++);
    }

    private Reviewing reviewing() {
        return assertInstanceOf(Reviewing.class, session.state());
    }

    @Test
    void startListsDecksInTreeOrder() {
        session.start();

        ChoosingDeck choosing = assertInstanceOf(ChoosingDeck.class, session.state());
        assertEquals(List.of("Default", "Japanese", "Japanese::Kanji"),
                choosing.decks().stream().map(DeckEntry::fullName).toList());
        assertEquals("Kanji", choosing.decks().get(2).shortName());
        assertEquals(1, choosing.decks().get(2).depth());
        assertEquals("Japanese", choosing.lastDeck());
        assertFalse(session.busy());
        assertTrue(changes > 0);
    }

    @Test
    void reviewsAWholeDeckThroughAnkisReviewer() {
        session.start();
        session.openDeck("Japanese");

        Reviewing first = reviewing();
        assertEquals(1, first.card().cardId());
        assertFalse(first.answerShown());
        assertEquals(2, first.counts().reviewCount());
        assertEquals(List.of("Japanese"), remembered);

        session.showAnswer();
        assertTrue(reviewing().answerShown());

        session.answer(3);
        assertEquals(2, reviewing().card().cardId());
        assertEquals(1, reviewing().counts().reviewCount());

        session.showAnswer();
        session.answer(1);

        assertEquals(new Finished("Japanese"), session.state());
        assertEquals(List.of("1:3", "2:1"), anki.answers);
        assertTrue(anki.calls.contains("guiStartCardTimer"));
    }

    @Test
    void undoTakesBackTheLastAnswer() {
        session.start();
        session.openDeck("Japanese");
        assertFalse(session.canUndo(), "nothing answered yet");

        session.showAnswer();
        session.answer(3);
        assertEquals(2, reviewing().card().cardId());
        assertTrue(session.canUndo());

        session.undo();
        assertEquals(1, reviewing().card().cardId(), "the undone card comes back");
        assertFalse(reviewing().answerShown());
        assertFalse(session.canUndo(), "only answers given in this session can be undone");
        assertEquals(List.of("1:3", "undo 1"), anki.answers);
    }

    @Test
    void undoWorksAfterFinishingTheDeck() {
        session.start();
        session.openDeck("Japanese::Kanji");
        session.showAnswer();
        session.answer(4);
        assertEquals(new Finished("Japanese::Kanji"), session.state());

        session.undo();
        assertEquals(3, reviewing().card().cardId());
    }

    @Test
    void startWithOpensTheDefaultDeckWhenAnkiHasIt() {
        session.startWith("Japanese::Kanji");
        assertEquals(3, reviewing().card().cardId());
        assertTrue(anki.calls.contains("guiDeckReview Japanese::Kanji"));
        assertEquals(List.of(), remembered, "the default deck isn't saved as the last one picked");

        ReviewSession other = new ReviewSession(anki, Runnable::run, "", d -> {});
        other.startWith("Gone");
        assertInstanceOf(ChoosingDeck.class, other.state(), "a missing default deck falls back to the picker");
    }

    @Test
    void replayAudioOnlyWhileReviewingAndWithoutBlocking() {
        session.start();
        session.replayAudio();
        assertFalse(anki.calls.contains("guiPlayAudio"));

        session.openDeck("Japanese");
        session.replayAudio();
        assertTrue(anki.calls.contains("guiPlayAudio"));
        assertFalse(session.busy());
        assertFalse(reviewing().answerShown());
    }

    @Test
    void cannotAnswerBeforeTheAnswerIsShown() {
        session.start();
        session.openDeck("Japanese");

        session.answer(3);

        assertTrue(anki.answers.isEmpty());
        assertEquals(1, reviewing().card().cardId());
    }

    @Test
    void ignoresEaseValuesAnkiDoesNotOffer() {
        session.start();
        session.openDeck("Japanese");
        session.showAnswer();

        session.answer(5);
        session.answer(0);

        assertTrue(anki.answers.isEmpty());
    }

    @Test
    void ignoresInputWhileARequestIsInFlight() {
        session.start();
        session.openDeck("Japanese");
        session.showAnswer();
        CompletableFuture<Optional<ReviewCard>> held = new CompletableFuture<>();
        anki.heldCurrentCard = held;

        session.answer(3); // waits on the held "is it still card 1?" check
        assertTrue(session.busy());
        session.answer(3); // a double press
        session.answer(4);
        session.showAnswer();

        held.complete(Optional.of(card(1)));

        assertEquals(List.of("1:3"), anki.answers, "exactly one answer reached Anki");
        assertEquals(2, reviewing().card().cardId());
        assertFalse(session.busy());
    }

    @Test
    void doesNotAnswerWhenAnkiMovedToAnotherCard() {
        session.start();
        session.openDeck("Japanese");
        session.showAnswer();
        // The player answered card 1 in Anki's own window meanwhile.
        anki.due.get("Japanese").poll();

        session.answer(3);

        Reviewing now = reviewing();
        assertEquals(2, now.card().cardId());
        assertTrue(now.cardChanged());
        assertFalse(now.answerShown());
        assertTrue(anki.answers.isEmpty(), "nothing was answered on the player's behalf");
    }

    @Test
    void emptyDeckIsFinishedStraightAway() {
        session.start();
        session.openDeck("Default");

        assertEquals(new Finished("Default"), session.state());
    }

    @Test
    void canPickAnotherDeckAfterFinishing() {
        session.start();
        session.openDeck("Default");

        session.openDeck("Japanese::Kanji");

        assertEquals(3, reviewing().card().cardId());
        assertEquals(List.of("Default", "Japanese::Kanji"), remembered);
    }

    @Test
    void failuresAreReportedAndCanBeRetried() {
        anki.failNext = new AnkiException(Kind.NOT_RUNNING, "connection refused");

        session.start();

        Failed failed = assertInstanceOf(Failed.class, session.state());
        assertEquals(Kind.NOT_RUNNING, failed.error().kind());
        assertFalse(session.busy());

        session.retry();

        assertInstanceOf(ChoosingDeck.class, session.state());
    }

    @Test
    void retryAfterAFailedAnswerReloadsTheCurrentCard() {
        session.start();
        session.openDeck("Japanese");
        session.showAnswer();
        anki.failNext = new AnkiException(Kind.TIMEOUT, "timed out");

        session.answer(3);
        assertInstanceOf(Failed.class, session.state());

        session.retry();

        assertEquals(1, reviewing().card().cardId());
        assertTrue(anki.answers.isEmpty());
    }

    @Test
    void tooOldAnkiConnectFailsTheStart() {
        anki.version = 5;

        session.start();

        assertEquals(Kind.BAD_VERSION, assertInstanceOf(Failed.class, session.state()).error().kind());
    }

    @Test
    void missingCountsDoNotFailTheSession() {
        session.start();
        anki.statsFail = true;

        session.openDeck("Japanese");

        Reviewing now = reviewing();
        assertEquals(1, now.card().cardId());
        assertNull(now.counts());
    }

    @Test
    void repliesAfterCloseAreDropped() {
        session.start();
        session.openDeck("Japanese");
        session.showAnswer();
        CompletableFuture<Optional<ReviewCard>> held = new CompletableFuture<>();
        anki.heldCurrentCard = held;
        session.answer(3);
        session.close();
        int before = changes;
        ReviewSession.State stateAtClose = session.state();

        held.complete(Optional.of(card(1)));

        assertEquals(before, changes, "the closed screen isn't told about later replies");
        assertEquals(stateAtClose, session.state());
        assertEquals(List.of("1:3"), anki.answers, "an answer given before closing still counts");
    }
}
