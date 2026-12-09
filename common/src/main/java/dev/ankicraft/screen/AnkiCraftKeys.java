package dev.ankicraft.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ankicraft.AnkiCraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** The key that opens the review screen. Each loader registers it and calls {@link #tick} every client tick. */
public final class AnkiCraftKeys {
    /** The "AnkiCraft" section in Controls; its name is the lang key key.category.ankicraft.main. */
    public static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(AnkiCraft.MOD_ID, "main"));
    public static final KeyMapping REVIEW = new KeyMapping("key.ankicraft.review", InputConstants.Type.KEYBOARD,
            InputConstants.KEY_K, CATEGORY);

    private AnkiCraftKeys() {}

    public static void tick(Minecraft minecraft) {
        while (REVIEW.consumeClick()) {
            if (minecraft.gui.screen() == null) {
                ReviewScreen.open(minecraft);
            }
        }
    }
}
