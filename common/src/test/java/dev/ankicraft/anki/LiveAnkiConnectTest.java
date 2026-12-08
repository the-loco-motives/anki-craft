package dev.ankicraft.anki;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ankicraft.anki.model.DeckStats;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Read-only checks against a real Anki with AnkiConnect on the default port. Skipped unless run
 * with {@code ./gradlew :common:test -PliveAnki}. Never calls anything that changes the collection
 * or the reviewer.
 */
@EnabledIfSystemProperty(named = "ankicraft.liveAnki", matches = "true")
class LiveAnkiConnectTest {
    private final AnkiConnectClient client =
            new AnkiConnectClient("127.0.0.1", 8765, System.getProperty("ankicraft.apiKey", ""), Duration.ofSeconds(5));

    @Test
    void talksToTheRealAnkiConnect() throws Exception {
        int version = client.checkVersion().get(10, TimeUnit.SECONDS);
        assertTrue(version >= AnkiConnectClient.API_VERSION);

        Map<String, Long> decks = client.deckNamesAndIds().get(10, TimeUnit.SECONDS);
        assertFalse(decks.isEmpty(), "every collection has at least the Default deck");

        // Every deck AnkiConnect reports stats for is one of the decks it listed, under the same id.
        // (It skips some, like an empty Default deck, so the counts can differ.)
        List<DeckStats> stats = client.deckStats(decks.keySet()).get(10, TimeUnit.SECONDS);
        assertFalse(stats.isEmpty() && decks.size() > 1, "stats for at least one deck");
        for (DeckStats s : stats) {
            assertEquals(decks.get(s.name()), s.deckId(), s.name());
        }
        System.out.printf("AnkiConnect %d, %d decks, stats for %d, %d due today in total%n",
                version, decks.size(), stats.size(), stats.stream().mapToInt(DeckStats::dueToday).sum());
    }
}
