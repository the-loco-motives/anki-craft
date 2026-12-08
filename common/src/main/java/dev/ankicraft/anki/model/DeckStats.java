package dev.ankicraft.anki.model;

/** Today's due counts for one deck, as AnkiConnect's {@code getDeckStats} reports them. */
public record DeckStats(long deckId, String name, int newCount, int learnCount, int reviewCount, int totalInDeck) {
    /** Cards Anki would show today: new + learning + review. */
    public int dueToday() {
        return newCount + learnCount + reviewCount;
    }
}
