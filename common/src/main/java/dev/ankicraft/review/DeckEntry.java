package dev.ankicraft.review;

import dev.ankicraft.anki.model.DeckStats;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** A row in the deck picker: a deck, where it sits in the deck tree, and its due counts. */
public record DeckEntry(String fullName, String shortName, int depth, DeckStats stats) {
    private static final String SEPARATOR = "::";

    /** Sorts decks the way Anki lists them: parents before their subdecks, names case-insensitive. */
    public static List<DeckEntry> tree(List<DeckStats> stats) {
        List<DeckEntry> entries = new ArrayList<>();
        for (DeckStats s : stats) {
            String[] parts = s.name().split(SEPARATOR, -1);
            entries.add(new DeckEntry(s.name(), parts[parts.length - 1], parts.length - 1, s));
        }
        entries.sort(Comparator.comparing(e -> e.fullName().toLowerCase(Locale.ROOT)
                .replace(SEPARATOR, "\u0000"))); // so "A::B" sorts right after "A", before "A B"
        return List.copyOf(entries);
    }
}
