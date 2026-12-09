package dev.ankicraft.screen;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * The mod's keys: K opens the review screen, and the due counter's on/off key starts unbound, so
 * it takes no key until the player picks one (in the mod's settings or under Controls). Each loader
 * registers them, and {@link AnkiCraftClient#tick} checks them every client tick.
 */
public final class AnkiCraftKeys {
    public static final KeyMapping REVIEW = new KeyMapping("key.ankicraft.review", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K, "key.categories.ankicraft");
    public static final KeyMapping TOGGLE_HUD = new KeyMapping("key.ankicraft.toggle_hud", InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(), "key.categories.ankicraft");

    private AnkiCraftKeys() {}

    public static void tick(Minecraft minecraft) {
        while (TOGGLE_HUD.consumeClick()) {
            AnkiHud.toggle(minecraft);
        }
        while (REVIEW.consumeClick()) {
            if (minecraft.screen == null) {
                ReviewScreen.open(minecraft);
            }
        }
    }
}
