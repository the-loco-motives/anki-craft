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

    /** One wrapped row: text, a horizontal rule, or an empty row. */
    record Row(FormattedCharSequence text, boolean separator) {}

    private CardText() {}

    static List<Row> layout(String html, Font font, int width) {
        List<Row> rows = new ArrayList<>();
        for (Line line : CardHtml.parse(html)) {
            if (line.separator()) {
                rows.add(new Row(FormattedCharSequence.EMPTY, true));
            } else if (line.isBlank()) {
                rows.add(new Row(FormattedCharSequence.EMPTY, false));
            } else {
                for (FormattedCharSequence part : font.split(toComponent(line), width)) {
                    rows.add(new Row(part, false));
                }
            }
        }
        return rows;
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
