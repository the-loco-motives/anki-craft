package dev.ankicraft.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ankicraft.AnkiCraft;
import dev.ankicraft.anki.AnkiException;
import dev.ankicraft.command.AnkiCraftCommands;
import dev.ankicraft.config.AnkiCraftConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/**
 * The mod's settings, opened from Mod Menu (Fabric) or the mods list (Forge/NeoForge). The keys
 * are saved with the game's key bindings as soon as they change; everything else is saved to
 * {@code config/ankicraft.json} when the screen closes (Done or Escape).
 */
public final class SettingsScreen extends Screen {
    private static final int COLUMN = 150;
    private static final int GAP = 10;
    private static final int KEY_BUTTON_WIDTH = 100;
    private static final int ERROR_COLOR = 0xFF5555;

    private final Screen parent;

    // The settings as edited; they survive the widgets being rebuilt (when the decks arrive).
    private String host;
    private String port;
    private String apiKey;
    private String timeoutSeconds;
    private String defaultDeck;
    private boolean pauseGame;
    private boolean hud;

    /** Deck names from Anki, once they arrive; null until then (or if Anki can't be reached). */
    private List<String> decks;
    private boolean decksRequested;
    private Component status = Component.empty();
    private int statusColor = 0xAAAAAA;

    /** A key's button (showing its binding) and its Reset button. */
    private record KeyRow(KeyMapping mapping, String labelKey, Button key, Button reset) {}

    private final List<KeyRow> keys = new ArrayList<>();
    /** The key whose button was clicked, until the next key or mouse button press; else null. */
    private KeyMapping listening;

    public SettingsScreen(Screen parent) {
        super(Component.translatable("ankicraft.settings.title"));
        this.parent = parent;
        AnkiCraftConfig config = AnkiCraft.config();
        host = config.host;
        port = String.valueOf(config.port);
        apiKey = config.apiKey;
        timeoutSeconds = formatSeconds(config.timeoutMs);
        defaultDeck = config.defaultDeck;
        pauseGame = config.pauseGame;
        hud = config.hud;
    }

    private int leftColumn() {
        return width / 2 - COLUMN - GAP / 2;
    }

    private int rightColumn() {
        return width / 2 + GAP / 2;
    }

    // Rows, from the top: the two keys, the two switches, the default deck, the address and API key
    // (labelled above), the timeout and the connection test (labelled above), then a status line.
    private static final int ROW_KEYS = 32;
    private static final int ROW_SWITCHES = 56;
    private static final int ROW_DECK = 80;
    private static final int ROW_ADDRESS = 118;
    private static final int ROW_TIMEOUT = 156;
    private static final int ROW_STATUS = 184;

    @Override
    protected void init() {
        int left = leftColumn();
        int right = rightColumn();

        keys.clear();
        keyRow(AnkiCraftKeys.REVIEW, "ankicraft.settings.key", left);
        keyRow(AnkiCraftKeys.TOGGLE_HUD, "ankicraft.settings.hud_key", right);
        refreshKeys();

        addRenderableWidget(CycleButton.<String>builder(this::deckName)
                .withValues(deckChoices())
                .withInitialValue(defaultDeck)
                .withTooltip(value -> Tooltip.create(Component.translatable("ankicraft.settings.deck.tooltip")))
                .create(left, ROW_DECK, COLUMN * 2 + GAP, 20, Component.translatable("ankicraft.settings.deck"),
                        (button, value) -> defaultDeck = value));

        addRenderableWidget(CycleButton.onOffBuilder(pauseGame)
                .withTooltip(value -> Tooltip.create(Component.translatable("ankicraft.settings.pause.tooltip")))
                .create(left, ROW_SWITCHES, COLUMN, 20, Component.translatable("ankicraft.settings.pause"),
                        (button, value) -> pauseGame = value));
        addRenderableWidget(CycleButton.onOffBuilder(hud)
                .withTooltip(value -> Tooltip.create(Component.translatable("ankicraft.settings.hud.tooltip")))
                .create(right, ROW_SWITCHES, COLUMN, 20, Component.translatable("ankicraft.settings.hud"),
                        (button, value) -> hud = value));

        EditBox hostBox = box(left, ROW_ADDRESS, KEY_BUTTON_WIDTH, "ankicraft.settings.host", host, 253);
        hostBox.setResponder(value -> {
            host = value;
            hostBox.setTextColor(value.isBlank() ? ERROR_COLOR : EditBox.DEFAULT_TEXT_COLOR);
        });
        EditBox portBox = box(left + KEY_BUTTON_WIDTH + 5, ROW_ADDRESS, COLUMN - KEY_BUTTON_WIDTH - 5,
                "ankicraft.settings.port", port, 5);
        portBox.setFilter(value -> value.chars().allMatch(Character::isDigit));
        portBox.setResponder(value -> {
            port = value;
            portBox.setTextColor(parsePort(value) < 0 ? ERROR_COLOR : EditBox.DEFAULT_TEXT_COLOR);
        });
        EditBox keyBox = box(right, ROW_ADDRESS, COLUMN, "ankicraft.settings.api_key", apiKey, 256);
        keyBox.setResponder(value -> apiKey = value);
        EditBox timeoutBox = box(left, ROW_TIMEOUT, COLUMN, "ankicraft.settings.timeout", timeoutSeconds, 4);
        timeoutBox.setFilter(value -> value.matches("[0-9]*(\\.[0-9]?)?"));
        timeoutBox.setResponder(value -> {
            timeoutSeconds = value;
            timeoutBox.setTextColor(parseTimeout(value) < 0 ? ERROR_COLOR : EditBox.DEFAULT_TEXT_COLOR);
        });

        addRenderableWidget(Button.builder(Component.translatable("ankicraft.settings.test"), b -> testConnection())
                .bounds(right, ROW_TIMEOUT, COLUMN, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, height - 28, 200, 20).build());

        if (!decksRequested) {
            decksRequested = true;
            loadDecks();
        }
    }

    private void keyRow(KeyMapping mapping, String labelKey, int x) {
        Button key = addRenderableWidget(Button.builder(Component.empty(), b -> {
                    listening = mapping;
                    refreshKeys();
                })
                .bounds(x, ROW_KEYS, KEY_BUTTON_WIDTH, 20).build());
        Button reset = addRenderableWidget(Button.builder(Component.translatable("controls.reset"), b -> {
                    listening = mapping;
                    bind(mapping.getDefaultKey());
                })
                .bounds(x + KEY_BUTTON_WIDTH + 5, ROW_KEYS, COLUMN - KEY_BUTTON_WIDTH - 5, 20).build());
        keys.add(new KeyRow(mapping, labelKey, key, reset));
    }

    private EditBox box(int x, int y, int boxWidth, String labelKey, String value, int maxLength) {
        EditBox box = new EditBox(font, x + 1, y + 1, boxWidth - 2, 18, Component.translatable(labelKey));
        box.setMaxLength(maxLength);
        box.setValue(value);
        return addRenderableWidget(box);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick); // the background, then the widgets
        g.drawCenteredString(font, title, width / 2, 15, 0xFFFFFF);
        label(g, "ankicraft.settings.address", leftColumn(), ROW_ADDRESS);
        label(g, "ankicraft.settings.api_key", rightColumn(), ROW_ADDRESS);
        label(g, "ankicraft.settings.timeout", leftColumn(), ROW_TIMEOUT);
        List<FormattedCharSequence> lines = font.split(status, COLUMN * 2 + GAP);
        for (int i = 0; i < Math.min(3, lines.size()); i++) {
            g.drawCenteredString(font, lines.get(i), width / 2, ROW_STATUS + i * (font.lineHeight + 1), statusColor);
        }
    }

    private void label(GuiGraphics g, String key, int x, int rowY) {
        g.drawString(font, Component.translatable(key), x, rowY - font.lineHeight - 2, 0xA0A0A0);
    }

    // ---- keys ----

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (listening != null) {
            // Escape clears the binding, as in the game's own Controls screen.
            bind(keyCode == GLFW.GLFW_KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(keyCode, scanCode));
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (listening != null) {
            bind(InputConstants.Type.MOUSE.getOrCreate(button));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void bind(InputConstants.Key key) {
        KeyMapping mapping = listening;
        listening = null;
        minecraft.options.setKey(mapping, key); // also saves options.txt
        KeyMapping.resetMapping();
        refreshKeys();
    }

    private void refreshKeys() {
        for (KeyRow row : keys) {
            KeyMapping mapping = row.mapping();
            row.reset().active = !mapping.isDefault();

            List<Component> clashes = new ArrayList<>();
            if (!mapping.isUnbound()) {
                for (KeyMapping other : minecraft.options.keyMappings) {
                    if (other != mapping && mapping.same(other)) {
                        clashes.add(Component.translatable(other.getName()));
                    }
                }
            }

            MutableComponent key = mapping.getTranslatedKeyMessage().copy();
            if (listening == mapping) {
                key = Component.literal("> ").append(key.withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE))
                        .append(" <").withStyle(ChatFormatting.YELLOW);
            } else if (!clashes.isEmpty()) {
                key = key.withStyle(ChatFormatting.RED);
            }
            row.key().setMessage(Component.translatable(row.labelKey(), key));
            row.key().setTooltip(clashes.isEmpty() ? null : Tooltip.create(Component.translatable(
                    "ankicraft.settings.clash", ComponentUtils.formatList(clashes, Component.literal(", ")))));
        }
    }

    // ---- default deck ----

    private Component deckName(String deck) {
        return deck.isEmpty() ? Component.translatable("ankicraft.settings.deck.ask") : Component.literal(deck);
    }

    /** "Choose each time", then Anki's decks; the saved deck stays a choice even if Anki is closed. */
    private List<String> deckChoices() {
        List<String> choices = new ArrayList<>();
        choices.add("");
        if (decks != null) {
            choices.addAll(decks);
        }
        if (!choices.contains(defaultDeck)) {
            choices.add(defaultDeck);
        }
        return choices;
    }

    private void loadDecks() {
        AnkiCraft.client().deckNamesAndIds().whenComplete((names, error) -> minecraft.execute(() -> {
            if (error == null && minecraft.screen == this) {
                decks = names.keySet().stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
                rebuildWidgets();
            }
        }));
    }

    // ---- connection ----

    private void testConnection() {
        AnkiCraftConfig settings = edited(AnkiCraft.config());
        String address = settings.host + ":" + settings.port;
        status = Component.translatable("ankicraft.ping.checking", address);
        statusColor = 0xAAAAAA;
        AnkiCraft.clientFor(settings).checkVersion().whenComplete((version, error) -> minecraft.execute(() -> {
            if (error == null) {
                status = Component.translatable("ankicraft.ping.ok", version);
                statusColor = 0x55FF55;
            } else {
                status = AnkiCraftCommands.describe(AnkiException.unwrap(error), address);
                statusColor = ERROR_COLOR;
            }
        }));
    }

    /**
     * A copy of {@code base} with the edits that are valid; an invalid host, port or timeout keeps
     * the saved value.
     */
    private AnkiCraftConfig edited(AnkiCraftConfig base) {
        AnkiCraftConfig out = new AnkiCraftConfig();
        out.host = host.isBlank() ? base.host : host.trim();
        out.port = parsePort(port) > 0 ? parsePort(port) : base.port;
        out.apiKey = apiKey.trim();
        out.timeoutMs = parseTimeout(timeoutSeconds) > 0 ? parseTimeout(timeoutSeconds) : base.timeoutMs;
        out.lastDeck = base.lastDeck;
        out.defaultDeck = defaultDeck;
        out.pauseGame = pauseGame;
        out.hud = hud;
        return out;
    }

    @Override
    public void onClose() {
        AnkiCraftConfig config = AnkiCraft.config();
        AnkiCraftConfig edited = edited(config);
        config.host = edited.host;
        config.port = edited.port;
        config.apiKey = edited.apiKey;
        config.timeoutMs = edited.timeoutMs;
        config.defaultDeck = edited.defaultDeck;
        config.pauseGame = edited.pauseGame;
        config.hud = edited.hud;
        AnkiCraft.saveConfig();
        AnkiHud.refreshSoon();
        minecraft.setScreen(parent);
    }

    /** 1-65535, or -1. */
    private static int parsePort(String value) {
        try {
            int p = Integer.parseInt(value.trim());
            return p >= 1 && p <= 65535 ? p : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Seconds as milliseconds, within the allowed range, or -1. */
    private static int parseTimeout(String value) {
        try {
            int ms = (int) Math.round(Double.parseDouble(value.trim()) * 1000);
            return ms >= AnkiCraftConfig.MIN_TIMEOUT_MS && ms <= AnkiCraftConfig.MAX_TIMEOUT_MS ? ms : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String formatSeconds(int ms) {
        return ms % 1000 == 0 ? String.valueOf(ms / 1000) : String.valueOf(ms / 1000.0);
    }
}
