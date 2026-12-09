package dev.ankicraft.screen;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * The key that opens the review screen. It starts unbound, so it can't clash with another mod's
 * keys; players pick one in the mod's settings or under Controls. Each loader registers it, and
 * {@link AnkiCraftClient#tick} checks it every client tick.
 */
public final class AnkiCraftKeys {
    public static final KeyMapping REVIEW = new KeyMapping("key.ankicraft.review", InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(), "key.categories.ankicraft");

    private AnkiCraftKeys() {}

    public static void tick(Minecraft minecraft) {
        while (REVIEW.consumeClick()) {
            if (minecraft.screen == null) {
                ReviewScreen.open(minecraft);
            }
        }
    }
}
