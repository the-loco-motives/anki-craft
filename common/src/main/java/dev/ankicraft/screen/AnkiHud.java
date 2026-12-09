package dev.ankicraft.screen;

import dev.ankicraft.AnkiCraft;
import dev.ankicraft.anki.AnkiClient;
import dev.ankicraft.anki.model.DeckStats;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * The corner counter shown while playing: "Anki: 43 due · 12 today". It asks Anki every couple of
 * minutes in the background, and again after a review or a settings change. When Anki can't be
 * reached it simply shows nothing.
 */
public final class AnkiHud {
    private static final long REFRESH_MS = 2 * 60_000L;
    private static final int MARGIN = 4;
    private static final int PADDING = 2;

    /** Cards left to study today (new + learning + review) and cards reviewed today. */
    record Counts(int due, int reviewedToday) {}

    private static Counts counts;
    private static long nextRefresh;
    private static boolean loading;
    /** Bumped to drop replies to requests made before a refresh was asked for. */
    private static int generation;

    private AnkiHud() {}

    /** Called every client tick: starts a refresh when one is due. */
    static void tick(Minecraft minecraft) {
        if (!AnkiCraft.config().hud) {
            counts = null;
            return;
        }
        long now = System.currentTimeMillis();
        if (minecraft.level == null || loading || now < nextRefresh) {
            return;
        }
        loading = true;
        nextRefresh = now + REFRESH_MS;
        int requested = ++generation;
        AnkiClient client = AnkiCraft.client();
        // Anki's top-level decks already include their subdecks, so their sum is the day's total.
        CompletableFuture<Integer> due = client.deckNamesAndIds()
                .thenCompose(decks -> client.deckStats(decks.keySet().stream().filter(d -> !d.contains("::")).toList()))
                .thenApply(AnkiHud::total);
        due.thenCombine(client.numCardsReviewedToday(), Counts::new)
                .whenComplete((result, error) -> minecraft.execute(() -> {
                    if (requested != generation) {
                        return;
                    }
                    loading = false;
                    counts = error == null ? result : null;
                }));
    }

    /** Switches the counter on or off (its key), saves that, and says so above the hotbar. */
    static void toggle(Minecraft minecraft) {
        AnkiCraft.config().hud = !AnkiCraft.config().hud;
        AnkiCraft.saveConfig();
        refreshSoon();
        Component message = Component.translatable(AnkiCraft.config().hud ? "ankicraft.hud.shown" : "ankicraft.hud.hidden");
        minecraft.gui.hud.setOverlayMessage(message, false);
    }

    /** Fetches fresh counts on the next tick (after reviewing, or when the settings change). */
    public static void refreshSoon() {
        generation++;
        loading = false;
        nextRefresh = 0;
    }

    private static int total(List<DeckStats> stats) {
        return stats.stream().mapToInt(s -> s.newCount() + s.learnCount() + s.reviewCount()).sum();
    }

    /** Draws the counter in the top-left corner, unless the HUD is hidden (F1) or F3 is open. */
    public static void render(GuiGraphicsExtractor g) {
        Minecraft minecraft = Minecraft.getInstance();
        Counts shown = counts;
        if (shown == null || !AnkiCraft.config().hud || minecraft.gui.hud.isHidden()
                || minecraft.getDebugOverlay().showDebugScreen()) {
            return;
        }
        Component text = shown.due() > 0
                ? Component.translatable("ankicraft.hud.due", shown.due(), shown.reviewedToday())
                : Component.translatable("ankicraft.hud.done", shown.reviewedToday());
        Font font = minecraft.font;
        int w = font.width(text);
        g.fill(MARGIN - PADDING, MARGIN - PADDING, MARGIN + w + PADDING, MARGIN + font.lineHeight + PADDING - 1,
                0x80000000);
        g.text(font, text, MARGIN, MARGIN, shown.due() > 0 ? 0xFFFFFFFF : 0xFF80FF80, true);
    }
}
