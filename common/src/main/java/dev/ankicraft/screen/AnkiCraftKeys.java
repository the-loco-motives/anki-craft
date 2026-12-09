package dev.ankicraft.screen;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** The key that opens the review screen. Each loader registers it and calls {@link #tick} every client tick. */
public final class AnkiCraftKeys {
    public static final KeyMapping REVIEW = new KeyMapping("key.ankicraft.review", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K, "key.categories.ankicraft");

    private AnkiCraftKeys() {}

    public static void tick(Minecraft minecraft) {
        while (REVIEW.consumeClick()) {
            if (minecraft.screen == null) {
                ReviewScreen.open(minecraft);
            }
        }
    }
}
