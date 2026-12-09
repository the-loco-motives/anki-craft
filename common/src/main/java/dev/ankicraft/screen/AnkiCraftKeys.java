package dev.ankicraft.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ankicraft.AnkiCraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * The mod's keys: K opens the review screen, and the due counter's on/off key starts unbound, so
 * it takes no key until the player picks one (in the mod's settings or under Controls). Each loader
 * registers them, and {@link AnkiCraftClient#tick} checks them every client tick.
 */
public final class AnkiCraftKeys {
    /** The "AnkiCraft" section in Controls; its name is the lang key key.category.ankicraft.main. */
    public static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(AnkiCraft.MOD_ID, "main"));
    public static final KeyMapping REVIEW = new KeyMapping("key.ankicraft.review", InputConstants.Type.KEYBOARD,
            InputConstants.KEY_K, CATEGORY);
    public static final KeyMapping TOGGLE_HUD = new KeyMapping("key.ankicraft.toggle_hud", InputConstants.Type.KEYBOARD,
            InputConstants.UNKNOWN.getValue(), CATEGORY);

    private AnkiCraftKeys() {}

    public static void tick(Minecraft minecraft) {
        while (TOGGLE_HUD.consumeClick()) {
            AnkiHud.toggle(minecraft);
        }
        while (REVIEW.consumeClick()) {
            if (minecraft.gui.screen() == null) {
                ReviewScreen.open(minecraft);
            }
        }
    }
}
