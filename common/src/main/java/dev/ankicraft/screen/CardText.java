package dev.ankicraft.screen;

import dev.ankicraft.render.CardHtml;
import dev.ankicraft.render.CardHtml.Align;
import dev.ankicraft.render.CardHtml.Line;
import dev.ankicraft.render.CardHtml.Run;
import dev.ankicraft.render.CardHtml.RunStyle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/** Turns a card's HTML into wrapped lines ready to draw, on a dark background. */
final class CardText {
    static final int CLOZE_COLOR = 0x55CCFF;
    static final int DIM_COLOR = 0xAAAAAA;
    /** Roughly what the screen's translucent black panel looks like over the world. */
    static final int PANEL_COLOR = 0x181818;
    /** The game's Unicode font, which is close to monospaced: used for maths source. */
    private static final FontDescription MATH_FONT =
            new FontDescription.Resource(Identifier.withDefaultNamespace("uniform"));
    /** Below this contrast with the background, a card's colour is replaced by a readable one. */
    private static final double MIN_CONTRAST = 3.0;

    /**
     * One row of the laid-out card: wrapped text, a horizontal rule, or an image drawn
     * {@code imageWidth} wide. {@code height} is how much vertical space it takes, in GUI units.
     */
    record Row(FormattedCharSequence text, boolean separator, CardImages.Texture image, int imageWidth, int height,
               Align align) {}

    /** The rows, and the card's own background colour (0xRRGGBB), or -1 to keep the screen's panel. */
    record Layout(List<Row> rows, int background) {}

    /** Where images come from and how big they may get. */
    record ImageSource(CardImages images, double guiScale, int maxHeight) {}

    private CardText() {}

    static Layout layout(String html, Font font, int width, ImageSource source) {
        CardHtml.Card card = CardHtml.parseCard(html);
        Colors colors = Colors.of(card);
        int lineHeight = font.lineHeight + 1;
        List<Row> rows = new ArrayList<>();
        for (Line line : card.lines()) {
            Align align = line.align();
            if (line.image() != null) {
                CardImages.Texture texture = source.images().get(line.image().file());
                if (texture != null) {
                    rows.add(imageRow(line.image(), texture, width, source, align));
                } else {
                    Component placeholder = Component.literal(CardHtml.IMAGE_PLACEHOLDER)
                            .withStyle(s -> s.withColor(DIM_COLOR));
                    rows.add(new Row(placeholder.getVisualOrderText(), false, null, 0, lineHeight, align));
                }
            } else if (line.separator()) {
                rows.add(new Row(FormattedCharSequence.EMPTY, true, null, 0, lineHeight, align));
            } else if (line.isBlank()) {
                rows.add(new Row(FormattedCharSequence.EMPTY, false, null, 0, lineHeight, align));
            } else {
                for (FormattedCharSequence part : font.split(toComponent(line, colors), width)) {
                    rows.add(new Row(part, false, null, 0, lineHeight, align));
                }
            }
        }
        return new Layout(rows, card.background());
    }

    /**
     * Sizes an image the way a browser would at 100% zoom: one CSS pixel per screen pixel, so the
     * GUI size is the pixel size divided by the GUI scale. Then it's shrunk to fit, keeping its shape.
     */
    private static Row imageRow(CardHtml.Image image, CardImages.Texture texture, int maxWidth, ImageSource source,
                                Align align) {
        double ow = texture.originalWidth();
        double oh = texture.originalHeight();
        double w = image.width() > 0 ? image.width() : image.height() > 0 ? image.height() * ow / oh : ow;
        double h = image.height() > 0 ? image.height() : w * oh / ow;
        w /= source.guiScale();
        h /= source.guiScale();
        double fit = Math.min(1.0, Math.min(maxWidth / w, source.maxHeight() / h));
        int dw = Math.max(1, (int) Math.round(w * fit));
        int dh = Math.max(1, (int) Math.round(h * fit));
        return new Row(FormattedCharSequence.EMPTY, false, texture, dw, dh + 4, align);
    }

    /** Where a row of {@code rowWidth} starts, in a card {@code width} wide starting at {@code left}. */
    static int x(Align align, int left, int width, int rowWidth) {
        return switch (align) {
            case LEFT -> left;
            case CENTER -> left + (width - rowWidth) / 2;
            case RIGHT -> left + width - rowWidth;
        };
    }

    static Component toComponent(Line line, Colors colors) {
        MutableComponent out = Component.empty();
        for (Run run : line.runs()) {
            out.append(Component.literal(run.text()).setStyle(style(run.style(), colors)));
        }
        return out;
    }

    private static Style style(RunStyle s, Colors colors) {
        Style style = Style.EMPTY.withBold(s.bold() || s.cloze()).withItalic(s.italic())
                .withUnderlined(s.underline()).withStrikethrough(s.strikethrough());
        if (s.math()) {
            style = style.withFont(MATH_FONT);
        }
        int color;
        if (s.dim()) {
            color = DIM_COLOR;
        } else if (s.cloze()) {
            // The note type's cloze colour (often a night-mode one) if it's readable, else ours.
            color = colors.readable(s.color()) ? s.color() : colors.readable(CLOZE_COLOR) ? CLOZE_COLOR : colors.text();
        } else {
            color = colors.readable(s.color()) ? s.color() : colors.text();
        }
        return style.withColor(TextColor.fromRgb(color));
    }

    /** The background a card's text sits on, and the colour text falls back to on it. */
    record Colors(int background, int text) {
        static Colors of(CardHtml.Card card) {
            int background = card.background() >= 0 ? card.background() : PANEL_COLOR;
            int fallback = CardHtml.luminance(background) > 0.4 ? 0x000000 : 0xFFFFFF;
            int text = card.color() >= 0 && CardHtml.contrast(card.color(), background) >= MIN_CONTRAST
                    ? card.color() : fallback;
            return new Colors(background, text);
        }

        boolean readable(int rgb) {
            return rgb >= 0 && CardHtml.contrast(rgb, background) >= MIN_CONTRAST;
        }
    }
}
