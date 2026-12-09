package dev.ankicraft.screen;

import net.minecraft.client.Minecraft;

/** What each loader calls every client tick. */
public final class AnkiCraftClient {
    private AnkiCraftClient() {}

    public static void tick(Minecraft minecraft) {
        AnkiCraftKeys.tick(minecraft);
        AnkiHud.tick(minecraft);
    }
}
