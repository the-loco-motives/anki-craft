package dev.ankicraft.screen;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ankicraft.AnkiCraft;
import dev.ankicraft.anki.model.DeckStats;
import dev.ankicraft.anki.model.ReviewCard;
import dev.ankicraft.command.AnkiCraftCommands;
import dev.ankicraft.render.CardHtml;
import dev.ankicraft.review.DeckEntry;
import dev.ankicraft.review.ReviewSession;
import dev.ankicraft.review.ReviewSession.ChoosingDeck;
import dev.ankicraft.review.ReviewSession.Connecting;
import dev.ankicraft.review.ReviewSession.Failed;
import dev.ankicraft.review.ReviewSession.Finished;
import dev.ankicraft.review.ReviewSession.Reviewing;
import dev.ankicraft.review.ReviewSession.State;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

/**
 * The review screen: a deck picker, then the card with Anki's answer buttons. It only draws
 * {@link ReviewSession}'s state and forwards input to it; Anki does all the scheduling.
 */
public final class ReviewScreen extends Screen {
    private static final int NEW_COLOR = 0x5599FF;
    private static final int LEARN_COLOR = 0xFF6666;
    private static final int REVIEW_COLOR = 0x55DD55;
    private static final int MUTED_COLOR = 0x777777;
    private static final int TOP = 36;
    private static final int DECK_ROW = 12;
    private static final int COUNT_COLUMN = 34;

    private final ReviewSession session;
    private final CardImages images;
    private volatile boolean dirty;
    private State shown;
    private int busyTicks;

    // Card view
    private List<CardText.Row> rows = List.of();
    /** The card's own background (0xRRGGBB), or -1 for the usual translucent panel. */
    private int cardBackground = -1;
    private int scroll;

    // Deck picker
    private int selected;
    private int deckScroll;

    private ReviewScreen(ReviewSession session) {
        super(Component.translatable("ankicraft.screen.title"));
        this.session = session;
        this.shown = session.state();
        session.setListener(() -> dirty = true);
        this.images = new CardImages(AnkiCraft.client(), Minecraft.getInstance(), () -> dirty = true);
    }

    /** Opens the screen and starts a session against the configured AnkiConnect. */
    public static void open(Minecraft minecraft) {
        ReviewSession session = new ReviewSession(AnkiCraft.client(), minecraft::execute,
                AnkiCraft.config().lastDeck, AnkiCraft::rememberDeck);
        minecraft.gui.setScreen(new ReviewScreen(session));
        session.start();
    }

    // ---- layout ----

    private int contentWidth() {
        return Math.min(width - 40, 380);
    }

    private int left() {
        return (width - contentWidth()) / 2;
    }

    private int bottom() {
        return height - 52;
    }

    private int buttonY() {
        return height - 32;
    }

    private int rowHeight() {
        return font.lineHeight + 1;
    }

    @Override
    protected void init() {
        State state = session.state();
        List<Button> buttons = new ArrayList<>();
        if (state instanceof Reviewing r) {
            CardText.ImageSource source = new CardText.ImageSource(images,
                    Math.max(1.0, Minecraft.getInstance().getWindow().getGuiScale()), (bottom() - TOP) * 3 / 5);
            String html = r.answerShown() ? r.card().answer() : r.card().question();
            CardText.Layout layout = CardText.layout(html, font, contentWidth(), source);
            rows = layout.rows();
            cardBackground = layout.background();
            if (CardHtml.hasAudio(html)) {
                Button replay = Button.builder(Component.literal(CardHtml.SOUND_PLACEHOLDER), b -> session.replayAudio())
                        .bounds(0, 0, 20, 20).tooltip(Tooltip.create(Component.translatable("ankicraft.screen.replay")))
                        .build();
                buttons.add(replay);
            }
            clampScroll();
            if (!r.answerShown()) {
                buttons.add(button(Component.translatable("ankicraft.screen.show_answer"), 150, session::showAnswer));
            } else {
                for (int ease : r.card().buttons()) {
                    buttons.add(button(easeLabel(r.card(), ease), 90, () -> session.answer(ease)));
                }
            }
        } else if (state instanceof ChoosingDeck) {
            buttons.add(button(Component.translatable("ankicraft.screen.refresh"), 100, session::start));
            buttons.add(closeButton());
        } else if (state instanceof Finished) {
            buttons.add(button(Component.translatable("ankicraft.screen.another_deck"), 140, session::start));
            buttons.add(closeButton());
        } else if (state instanceof Failed) {
            buttons.add(button(Component.translatable("ankicraft.screen.retry"), 100, session::retry));
            buttons.add(closeButton());
        } else {
            buttons.add(closeButton());
        }
        // A close button in the top-right corner, on every page (Esc does the same).
        addRenderableWidget(Button.builder(Component.literal("×"), b -> onClose())
                .bounds(width - 24, 4, 20, 20).tooltip(Tooltip.create(Component.translatable("ankicraft.screen.close_hint")))
                .build());
        // Undo sits in the top-left corner, away from the answer buttons.
        if (session.canUndo()) {
            addRenderableWidget(Button.builder(Component.translatable("ankicraft.screen.undo"), b -> session.undo())
                    .bounds(4, 4, 50, 20).tooltip(Tooltip.create(Component.translatable("ankicraft.screen.undo_hint")))
                    .build());
        }
        // Centre the row of buttons, narrowing the wide ones if the screen is too narrow for them
        // (a large GUI scale on a small window).
        int gap = 4;
        int total = buttons.stream().mapToInt(Button::getWidth).sum() + gap * (buttons.size() - 1);
        int room = width - 8;
        if (total > room) {
            int fixed = buttons.stream().mapToInt(Button::getWidth).filter(w -> w <= 40).sum()
                    + gap * (buttons.size() - 1);
            int flexible = total - fixed;
            for (Button b : buttons) {
                if (b.getWidth() > 40) {
                    b.setWidth(Math.max(40, b.getWidth() * (room - fixed) / flexible));
                }
            }
            total = buttons.stream().mapToInt(Button::getWidth).sum() + gap * (buttons.size() - 1);
        }
        int x = (width - total) / 2;
        for (Button b : buttons) {
            b.setPosition(x, buttonY());
            addRenderableWidget(b);
            x += b.getWidth() + gap;
        }
    }

    /** A button that is greyed out while Anki is busy. */
    private Button button(Component label, int buttonWidth, Runnable action) {
        Button button = Button.builder(label, b -> action.run()).bounds(0, 0, buttonWidth, 20).build();
        button.active = !session.busy();
        return button;
    }

    /** Close works even while waiting for Anki. */
    private Button closeButton() {
        return Button.builder(Component.translatable("ankicraft.screen.close"), b -> onClose())
                .bounds(0, 0, 100, 20).build();
    }

    private static Component easeLabel(ReviewCard card, int ease) {
        Component name = Component.translatable("ankicraft.screen.ease." + easeName(card, ease));
        String interval = card.intervalFor(ease);
        return interval.isEmpty() ? name : Component.translatable("ankicraft.screen.ease_with_interval", name, interval);
    }

    /** Anki's button names: four buttons are Again/Hard/Good/Easy; three are Again/Good/Easy. */
    private static String easeName(ReviewCard card, int ease) {
        if (card.buttons().size() >= 4) {
            return switch (ease) {
                case 1 -> "again";
                case 2 -> "hard";
                case 3 -> "good";
                default -> "easy";
            };
        }
        return switch (ease) {
            case 1 -> "again";
            case 2 -> "good";
            default -> "easy";
        };
    }

    /** The ease that means "Good" for this card's buttons. */
    private static int goodEase(ReviewCard card) {
        return card.buttons().size() >= 4 ? 3 : 2;
    }

    // ---- state ----

    @Override
    public void tick() {
        busyTicks = session.busy() ? busyTicks + 1 : 0;
        if (dirty) {
            dirty = false;
            State next = session.state();
            if (next != shown) {
                stateChanged(shown, next);
                shown = next;
            }
            rebuildWidgets();
        }
    }

    private void stateChanged(State before, State after) {
        if (after instanceof Reviewing r) {
            boolean sameCard = before instanceof Reviewing b && b.card().cardId() == r.card().cardId();
            if (!sameCard) {
                scroll = 0;
                images.clear();
            }
        } else if (after instanceof ChoosingDeck c) {
            selected = 0;
            for (int i = 0; i < c.decks().size(); i++) {
                if (c.decks().get(i).fullName().equals(c.lastDeck())) {
                    selected = i;
                }
            }
            deckScroll = 0;
            revealSelected(c);
        }
    }

    @Override
    public void removed() {
        session.close();
        images.close();
    }

    @Override
    public boolean isPauseScreen() {
        return AnkiCraft.config().pauseGame;
    }

    // ---- drawing ----

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // Draws the buttons (the game draws the blurred background before this). The card is drawn
        // on top afterwards; it never overlaps the buttons. Text colours are ARGB: without alpha
        // the text would be invisible.
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int left = left();
        int cw = contentWidth();
        State state = session.state();
        int panel = state instanceof Reviewing && cardBackground >= 0 ? 0xF0000000 | cardBackground : 0xA0000000;
        g.fill(left - 8, TOP - 4, left + cw + 8, bottom() + 4, panel);

        if (state instanceof Reviewing r) {
            renderCard(g, r);
        } else if (state instanceof ChoosingDeck c) {
            renderDecks(g, c, mouseX, mouseY);
        } else if (state instanceof Finished f) {
            g.centeredText(font, title, width / 2, 10, 0xFFFFFFFF);
            centredWrapped(g, Component.translatable("ankicraft.screen.finished", f.deck()), TOP + 20, 0xFFFFFFFF);
        } else if (state instanceof Failed f) {
            g.centeredText(font, title, width / 2, 10, 0xFFFFFFFF);
            MutableComponent message = AnkiCraftCommands.describe(f.error(), AnkiCraft.client().address());
            centredWrapped(g, message, TOP + 20, 0xFFFF7777);
        } else if (state instanceof Connecting) {
            g.centeredText(font, title, width / 2, 10, 0xFFFFFFFF);
            g.centeredText(font, Component.translatable("ankicraft.screen.connecting"), width / 2,
                    TOP + 20, 0xFFAAAAAA);
        }

        Component notice = null;
        int noticeColor = 0xFFAAAAAA;
        if (busyTicks > 6 && !(state instanceof Connecting)) {
            notice = Component.translatable("ankicraft.screen.waiting");
        } else if (state instanceof Reviewing r && r.cardChanged()) {
            notice = Component.translatable("ankicraft.screen.card_changed");
            noticeColor = 0xFFFFDD55;
        }
        if (notice != null) {
            g.centeredText(font, notice, width / 2, bottom() + 8, noticeColor);
        }
        if (!pausesGame()) {
            g.centeredText(font, Component.translatable("ankicraft.screen.no_pause"), width / 2,
                    height - 10, 0xFF000000 | MUTED_COLOR);
        }
    }

    /** Whether the game is actually paused behind the screen (never in multiplayer). */
    private boolean pausesGame() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null
                || isPauseScreen() && mc.hasSingleplayerServer() && !mc.getSingleplayerServer().isPublished();
    }

    private void renderCard(GuiGraphicsExtractor g, Reviewing r) {
        g.centeredText(font, Component.literal(r.deck()), width / 2, 8, 0xFFFFFFFF);
        DeckStats counts = r.counts();
        if (counts != null) {
            MutableComponent line = Component.empty()
                    .append(count(counts.newCount(), NEW_COLOR)).append("  ")
                    .append(count(counts.learnCount(), LEARN_COLOR)).append("  ")
                    .append(count(counts.reviewCount(), REVIEW_COLOR));
            g.centeredText(font, line, width / 2, 20, 0xFFFFFFFF);
        }

        int left = left();
        int cw = contentWidth();
        int top = TOP;
        int bottom = bottom();
        g.enableScissor(left - 8, top, left + cw + 8, bottom);
        int y = top + 4 - scroll;
        for (CardText.Row row : rows) {
            int rowH = row.height();
            if (y + rowH >= top && y <= bottom) {
                if (row.image() != null) {
                    CardImages.Texture t = row.image();
                    int ih = rowH - 4;
                    int x0 = CardText.x(row.align(), left, cw, row.imageWidth());
                    g.blit(t.id(), x0, y + 2, x0 + row.imageWidth(), y + 2 + ih, 0f, 1f, 0f, 1f);
                } else if (row.separator()) {
                    g.fill(left, y + rowH / 2 - 1, left + cw, y + rowH / 2, 0x60FFFFFF);
                } else {
                    int w = font.width(row.text());
                    g.text(font, row.text(), CardText.x(row.align(), left, cw, w), y, 0xFFFFFFFF, true);
                }
            }
            y += rowH;
        }
        g.disableScissor();
        // A thin bar showing where the scroll is, when the card is taller than the view.
        int max = maxScroll();
        if (max > 0) {
            int view = bottom - top;
            int bar = Math.max(10, view * view / (view + max));
            int barY = top + (view - bar) * scroll / max;
            g.fill(left + cw + 5, barY, left + cw + 7, barY + bar, 0x80FFFFFF);
        }
    }

    private static Component count(int value, int color) {
        return Component.literal(String.valueOf(value)).withStyle(s -> s.withColor(value == 0 ? MUTED_COLOR : color));
    }

    private void renderDecks(GuiGraphicsExtractor g, ChoosingDeck c, int mouseX, int mouseY) {
        g.centeredText(font, Component.translatable("ankicraft.screen.choose_deck"), width / 2, 10, 0xFFFFFFFF);
        int left = left();
        int right = left + contentWidth();
        drawRight(g, Component.translatable("ankicraft.screen.column.new"), right - COUNT_COLUMN * 2, 24, NEW_COLOR);
        drawRight(g, Component.translatable("ankicraft.screen.column.learn"), right - COUNT_COLUMN, 24, LEARN_COLOR);
        drawRight(g, Component.translatable("ankicraft.screen.column.due"), right, 24, REVIEW_COLOR);

        List<DeckEntry> decks = c.decks();
        if (decks.isEmpty()) {
            g.centeredText(font, Component.translatable("ankicraft.screen.no_decks"), width / 2, TOP + 20, 0xFFAAAAAA);
            return;
        }
        int hovered = deckAt(mouseX, mouseY);
        int visible = visibleDeckRows();
        for (int i = 0; i < visible && deckScroll + i < decks.size(); i++) {
            int index = deckScroll + i;
            DeckEntry deck = decks.get(index);
            int y = TOP + i * DECK_ROW;
            if (index == selected || index == hovered) {
                g.fill(left - 4, y, right + 4, y + DECK_ROW, index == selected ? 0x40FFFFFF : 0x20FFFFFF);
            }
            int nameX = left + deck.depth() * 10;
            int nameWidth = right - COUNT_COLUMN * 3 - nameX - 4;
            String name = font.plainSubstrByWidth(deck.shortName(), nameWidth);
            g.text(font, name, nameX, y + 2, deck.fullName().equals(c.lastDeck()) ? 0xFFFFFF88 : 0xFFFFFFFF, true);
            DeckStats s = deck.stats();
            drawRight(g, count(s.newCount(), NEW_COLOR), right - COUNT_COLUMN * 2, y + 2, 0xFFFFFFFF);
            drawRight(g, count(s.learnCount(), LEARN_COLOR), right - COUNT_COLUMN, y + 2, 0xFFFFFFFF);
            drawRight(g, count(s.reviewCount(), REVIEW_COLOR), right, y + 2, 0xFFFFFFFF);
        }
        if (decks.size() > visible) {
            int view = visible * DECK_ROW;
            int bar = Math.max(10, view * visible / decks.size());
            int barY = TOP + (view - bar) * deckScroll / Math.max(1, decks.size() - visible);
            g.fill(right + 5, barY, right + 7, barY + bar, 0x80FFFFFF);
        }
    }

    private void drawRight(GuiGraphicsExtractor g, Component text, int right, int y, int color) {
        g.text(font, text, right - font.width(text), y, 0xFF000000 | color, true);
    }

    private void centredWrapped(GuiGraphicsExtractor g, Component text, int y, int color) {
        for (FormattedCharSequence line : font.split(text, contentWidth())) {
            g.centeredText(font, line, width / 2, y, 0xFF000000 | color);
            y += rowHeight();
        }
    }

    // ---- scrolling ----

    private int maxScroll() {
        return Math.max(0, rows.stream().mapToInt(CardText.Row::height).sum() + 8 - (bottom() - TOP));
    }

    private void clampScroll() {
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
    }

    private int visibleDeckRows() {
        return Math.max(1, (bottom() - TOP) / DECK_ROW);
    }

    private int deckAt(double mouseX, double mouseY) {
        if (!(session.state() instanceof ChoosingDeck c) || mouseX < left() - 4 || mouseX > left() + contentWidth() + 4
                || mouseY < TOP) {
            return -1;
        }
        int row = (int) ((mouseY - TOP) / DECK_ROW);
        int index = deckScroll + row;
        return row < visibleDeckRows() && index < c.decks().size() ? index : -1;
    }

    private void revealSelected(ChoosingDeck c) {
        int visible = visibleDeckRows();
        if (selected < deckScroll) {
            deckScroll = selected;
        } else if (selected >= deckScroll + visible) {
            deckScroll = selected - visible + 1;
        }
        deckScroll = Math.max(0, Math.min(deckScroll, Math.max(0, c.decks().size() - visible)));
    }

    // ---- input ----

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double delta) {
        State state = session.state();
        if (state instanceof Reviewing) {
            scroll -= (int) (delta * rowHeight() * 3);
            clampScroll();
            return true;
        }
        if (state instanceof ChoosingDeck c) {
            int visible = visibleDeckRows();
            deckScroll = Math.max(0, Math.min(deckScroll - (int) Math.signum(delta) * 3,
                    Math.max(0, c.decks().size() - visible)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        int index = deckAt(event.x(), event.y());
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && index >= 0 && session.state() instanceof ChoosingDeck c) {
            selected = index;
            session.openDeck(c.decks().get(index).fullName());
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_Z && event.hasControlDown() && !event.hasShiftDown() && !event.hasAltDown()) {
            session.undo();
            return true;
        }
        if (event.key() != InputConstants.KEY_ESCAPE && handleKey(event.key())) {
            return true;
        }
        return super.keyPressed(event);
    }

    private boolean handleKey(int key) {
        boolean confirm = key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
        State state = session.state();
        if (state instanceof Reviewing r) {
            if (confirm) {
                if (r.answerShown()) {
                    session.answer(goodEase(r.card()));
                } else {
                    session.showAnswer();
                }
                return true;
            }
            if (key == InputConstants.KEY_R) {
                session.replayAudio();
                return true;
            }
            int ease = switch (key) {
                case InputConstants.KEY_1, InputConstants.KEY_NUMPAD1 -> 1;
                case InputConstants.KEY_2, InputConstants.KEY_NUMPAD2 -> 2;
                case InputConstants.KEY_3, InputConstants.KEY_NUMPAD3 -> 3;
                case InputConstants.KEY_4, InputConstants.KEY_NUMPAD4 -> 4;
                default -> 0;
            };
            if (ease > 0) {
                session.answer(ease);
                return true;
            }
            int step = switch (key) {
                case InputConstants.KEY_UP -> -rowHeight() * 2;
                case InputConstants.KEY_DOWN -> rowHeight() * 2;
                case InputConstants.KEY_PAGEUP -> -(bottom() - TOP - rowHeight());
                case InputConstants.KEY_PAGEDOWN -> bottom() - TOP - rowHeight();
                default -> 0;
            };
            if (step != 0) {
                scroll += step;
                clampScroll();
                return true;
            }
            return false;
        }
        if (state instanceof ChoosingDeck c && !c.decks().isEmpty()) {
            int move = switch (key) {
                case InputConstants.KEY_UP -> -1;
                case InputConstants.KEY_DOWN -> 1;
                case InputConstants.KEY_PAGEUP -> -visibleDeckRows();
                case InputConstants.KEY_PAGEDOWN -> visibleDeckRows();
                case InputConstants.KEY_HOME -> -c.decks().size();
                case InputConstants.KEY_END -> c.decks().size();
                default -> 0;
            };
            if (move != 0) {
                selected = Math.max(0, Math.min(c.decks().size() - 1, selected + move));
                revealSelected(c);
                return true;
            }
            if (confirm) {
                session.openDeck(c.decks().get(selected).fullName());
                return true;
            }
            return false;
        }
        if (confirm && state instanceof Finished) {
            session.start();
            return true;
        }
        if (confirm && state instanceof Failed) {
            session.retry();
            return true;
        }
        return false;
    }
}
