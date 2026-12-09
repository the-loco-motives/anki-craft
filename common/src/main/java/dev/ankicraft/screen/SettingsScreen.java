package dev.ankicraft.screen;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;

/**
 * The mod's settings, opened from Mod Menu (Fabric) or the mods list (Forge/NeoForge). For now it
 * holds the key that opens the review screen; it's saved with the game's own key bindings.
 */
public final class SettingsScreen extends Screen {
    private static final int ROW_Y = 50;
    private static final int KEY_BUTTON_WIDTH = 100;
    private static final int RESET_BUTTON_WIDTH = 50;

    private final Screen parent;
    private Button keyButton;
    private Button resetButton;
    /** True after the key button is clicked, until the next key or mouse button press. */
    private boolean listening;

    public SettingsScreen(Screen parent) {
        super(Component.translatable("ankicraft.settings.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int right = width / 2 + 155;
        resetButton = addRenderableWidget(Button.builder(Component.translatable("controls.reset"),
                        b -> bind(AnkiCraftKeys.REVIEW.getDefaultKey()))
                .bounds(right - RESET_BUTTON_WIDTH, ROW_Y, RESET_BUTTON_WIDTH, 20).build());
        keyButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
                    listening = true;
                    refresh();
                })
                .bounds(right - RESET_BUTTON_WIDTH - 5 - KEY_BUTTON_WIDTH, ROW_Y, KEY_BUTTON_WIDTH, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, height - 28, 200, 20).build());
        refresh();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick); // the background, then the buttons
        g.centeredText(font, title, width / 2, 15, 0xFFFFFFFF);
        g.text(font, Component.translatable(AnkiCraftKeys.REVIEW.getName()), width / 2 - 155,
                ROW_Y + (20 - font.lineHeight) / 2 + 1, 0xFFFFFFFF);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (listening) {
            // Escape clears the binding, as in the game's own Controls screen.
            bind(event.key() == InputConstants.KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(event));
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (listening) {
            bind(InputConstants.Type.MOUSE.getOrCreate(event.button()));
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private void bind(InputConstants.Key key) {
        listening = false;
        AnkiCraftKeys.REVIEW.setKey(key);
        minecraft.options.save();
        KeyMapping.resetMapping();
        refresh();
    }

    private void refresh() {
        KeyMapping review = AnkiCraftKeys.REVIEW;
        resetButton.active = !review.isDefault();

        List<Component> clashes = new ArrayList<>();
        if (!review.isUnbound()) {
            for (KeyMapping other : minecraft.options.keyMappings) {
                if (other != review && review.same(other)) {
                    clashes.add(Component.translatable(other.getName()));
                }
            }
        }

        MutableComponent label = review.getTranslatedKeyMessage().copy();
        if (listening) {
            label = Component.literal("> ").append(label.withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE))
                    .append(" <").withStyle(ChatFormatting.YELLOW);
        } else if (!clashes.isEmpty()) {
            label = label.withStyle(ChatFormatting.RED);
        }
        keyButton.setMessage(label);
        keyButton.setTooltip(clashes.isEmpty() ? null : Tooltip.create(Component.translatable(
                "ankicraft.settings.clash", ComponentUtils.formatList(clashes, Component.literal(", ")))));
    }
}
