package dev.ankicraft.screen;

import dev.ankicraft.render.CardHtml;
import dev.ankicraft.render.CardHtml.Line;
import dev.ankicraft.render.CardHtml.Run;
import dev.ankicraft.render.CardHtml.RunStyle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;

/** Turns a card's HTML into wrapped lines ready to draw, on a dark background. */
final class CardText {
    static final int CLOZE_COLOR = 0x55CCFF;
    static final int DIM_COLOR = 0xAAAAAA;

    /**
     * One row of the laid-out card: wrapped text, a horizontal rule, or an image drawn
     * {@code imageWidth} wide. {@code height} is how much vertical space it takes, in GUI units.
     */
    record Row(FormattedCharSequence text, boolean separator, CardImages.Texture image, int imageWidth, int height) {}

    /** Where images come from and how big they may get. */
    record ImageSource(CardImages images, double guiScale, int maxHeight) {}

    private CardText() {}

    static List<Row> layout(String html, Font font, int width, ImageSource source) {
        int lineHeight = font.lineHeight + 1;
        List<Row> rows = new ArrayList<>();
        for (Line line : CardHtml.parse(html)) {
            if (line.image() != null) {
                CardImages.Texture texture = source.images().get(line.image().file());
                if (texture != null) {
                    rows.add(imageRow(line.image(), texture, width, source));
                } else {
                    Component placeholder = Component.literal(CardHtml.IMAGE_PLACEHOLDER)
                            .withStyle(s -> s.withColor(DIM_COLOR));
                    rows.add(new Row(placeholder.getVisualOrderText(), false, null, 0, lineHeight));
                }
            } else if (line.separator()) {
                rows.add(new Row(FormattedCharSequence.EMPTY, true, null, 0, lineHeight));
            } else if (line.isBlank()) {
                rows.add(new Row(FormattedCharSequence.EMPTY, false, null, 0, lineHeight));
            } else {
                for (FormattedCharSequence part : font.split(toComponent(line), width)) {
                    rows.add(new Row(part, false, null, 0, lineHeight));
                }
            }
        }
        return rows;
    }

    /**
     * Sizes an image the way a browser would at 100% zoom: one CSS pixel per screen pixel, so the
     * GUI size is the pixel size divided by the GUI scale. Then it's shrunk to fit, keeping its shape.
     */
    private static Row imageRow(CardHtml.Image image, CardImages.Texture texture, int maxWidth, ImageSource source) {
        double ow = texture.originalWidth();
        double oh = texture.originalHeight();
        double w = image.width() > 0 ? image.width() : image.height() > 0 ? image.height() * ow / oh : ow;
        double h = image.height() > 0 ? image.height() : w * oh / ow;
        w /= source.guiScale();
        h /= source.guiScale();
        double fit = Math.min(1.0, Math.min(maxWidth / w, source.maxHeight() / h));
        int dw = Math.max(1, (int) Math.round(w * fit));
        int dh = Math.max(1, (int) Math.round(h * fit));
        return new Row(FormattedCharSequence.EMPTY, false, texture, dw, dh + 4);
    }

    static Component toComponent(Line line) {
        MutableComponent out = Component.empty();
        for (Run run : line.runs()) {
            out.append(Component.literal(run.text()).setStyle(style(run.style())));
        }
        return out;
    }

    private static Style style(RunStyle s) {
        Style style = Style.EMPTY.withBold(s.bold() || s.cloze()).withItalic(s.italic())
                .withUnderlined(s.underline()).withStrikethrough(s.strikethrough());
        int color = s.cloze() ? CLOZE_COLOR : s.dim() ? DIM_COLOR : readable(s.color());
        return color < 0 ? style : style.withColor(TextColor.fromRgb(color));
    }

    /** The card's colour, or -1 (default white) when it would be too dark to read on the screen. */
    private static int readable(int rgb) {
        if (rgb < 0) {
            return -1;
        }
        int r = rgb >> 16 & 0xFF;
        int g = rgb >> 8 & 0xFF;
        int b = rgb & 0xFF;
        return 0.299 * r + 0.587 * g + 0.114 * b < 90 ? -1 : rgb;
    }
}
