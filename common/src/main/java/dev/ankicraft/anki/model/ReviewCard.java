package dev.ankicraft.anki.model;

import dev.ankicraft.render.CardHtml;
import java.util.List;

/**
 * The card Anki's reviewer is showing, from AnkiConnect's {@code guiCurrentCard}.
 *
 * @param question    rendered front, as HTML
 * @param answer      rendered back, as HTML (Anki repeats the front above {@code <hr id=answer>})
 * @param css         the note type's styling
 * @param buttons     the answer buttons Anki offers, as ease values (1 = Again ... 4 = Easy)
 * @param nextReviews the interval label for each button, in the same order (for example "&lt;10m")
 */
public record ReviewCard(
        long cardId,
        String deckName,
        String modelName,
        String question,
        String answer,
        String css,
        List<Integer> buttons,
        List<String> nextReviews) {

    public ReviewCard {
        buttons = List.copyOf(buttons);
        nextReviews = List.copyOf(nextReviews);
    }

    /** The interval label for an ease, or an empty string when Anki didn't give one. */
    public String intervalFor(int ease) {
        int index = buttons.indexOf(ease);
        return index >= 0 && index < nextReviews.size() ? CardHtml.stripDirectionMarks(nextReviews.get(index)) : "";
    }
}
