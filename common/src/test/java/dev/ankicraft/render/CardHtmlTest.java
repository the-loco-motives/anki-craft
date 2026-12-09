package dev.ankicraft.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.ankicraft.render.CardHtml.Align;
import dev.ankicraft.render.CardHtml.Line;
import dev.ankicraft.render.CardHtml.Run;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Card HTML in the shapes Anki note types produce (made-up content). */
class CardHtmlTest {
    private static List<String> text(String html) {
        return CardHtml.parse(html).stream().map(l -> l.separator() ? "---"
                : l.image() != null ? "img:" + l.image().file() : l.plainText()).toList();
    }

    private static Run runWith(String html, String text) {
        return CardHtml.parse(html).stream().flatMap(l -> l.runs().stream())
                .filter(r -> r.text().contains(text)).findFirst().orElseThrow(() -> new AssertionError(text));
    }

    @Test
    void plainTextIsOneLine() {
        assertEquals(List.of("hello world"), text("  hello \n  world  "));
    }

    @Test
    void blocksAndBreaksMakeLines() {
        assertEquals(List.of("front", "back", "more"), text("<div>front</div><div>back<br>more</div>"));
        assertEquals(List.of("a", "", "b"), text("a<br><br><br>b"), "runs of blank lines squeeze to one");
        assertEquals(List.of("one", "two"), text("<p>one<p>two"), "unclosed paragraphs");
    }

    @Test
    void ankisAnswerSeparatorBecomesARule() {
        assertEquals(List.of("Front", "---", "Back"), text("Front\n\n<hr id=answer>\n\nBack"));
    }

    @Test
    void dropsScriptsStylesAndHiddenParts() {
        String html = """
                <style>.card { color: black; } a < b</style>
                <script>if (a < b) { document.write("<div>no</div>"); }</script>
                <template><div>template</div></template>
                <svg><path d="M0 0"/><text>svg</text></svg>
                <div style="display: none">hidden</div><div hidden>also hidden</div>
                <button>Play</button>
                <div>shown</div>""";
        assertEquals(List.of("shown"), text(html));
    }

    @Test
    void dropsComments() {
        assertEquals(List.of("kept"), text("<!-- {{#Field}} <div>x</div> -->kept"));
    }

    @Test
    void rubyBecomesBaseWithReading() {
        assertEquals(List.of("食(た)べる"), text("<ruby>食<rt>た</rt></ruby>べる"));
        assertEquals(List.of("日本(にほん)"), text("<ruby><rb>日本</rb><rp>(</rp><rt>にほん</rt><rp>)</rp></ruby>"));
        assertEquals(List.of("漢(かん)字(じ)"),
                text("<ruby><rb>漢</rb><rt>かん</rt><rb>字</rb><rt>じ</rt></ruby>"));
        assertEquals(List.of("空"), text("<ruby>空<rt></rt></ruby>"), "empty readings add nothing");
        assertTrue(runWith("<ruby>食<rt>た</rt></ruby>", "(た)").style().dim());
    }

    @Test
    void stylesCarryOver() {
        assertTrue(runWith("<b>bold</b>", "bold").style().bold());
        assertTrue(runWith("<strong><i>both</i></strong>", "both").style().italic());
        assertTrue(runWith("<strong><i>both</i></strong>", "both").style().bold());
        assertTrue(runWith("<u>under</u>", "under").style().underline());
        assertTrue(runWith("<s>gone</s>", "gone").style().strikethrough());
        assertTrue(runWith("<span style='font-weight: 700'>heavy</span>", "heavy").style().bold());
        assertFalse(runWith("<b>bold</b> plain", "plain").style().bold(), "styles end with their tag");
    }

    @Test
    void colorsFromFontTagsAndInlineCss() {
        assertEquals(0xFF0000, runWith("<font color=\"#f00\">red</font>", "red").style().color());
        assertEquals(0x78909C, runWith("<font color=\"#78909C\">grey</font>", "grey").style().color());
        assertEquals(0x0000FF, runWith("<span style=\"color: blue;\">blue</span>", "blue").style().color());
        assertEquals(0x0A141E, runWith("<span style=\"color:rgb(10, 20, 30)\">rgb</span>", "rgb").style().color());
        assertEquals(-1, runWith("<span style=\"color: var(--x)\">var</span>", "var").style().color());
    }

    @Test
    void clozeIsHighlighted() {
        Run cloze = runWith("Tokyo is in <span class=cloze data-cloze=\"x\">[...]</span>.", "[...]");
        assertTrue(cloze.style().cloze());
        assertEquals(List.of("Tokyo is in [...]."), text("Tokyo is in <span class=cloze>[...]</span>."));
    }

    @Test
    void imagesAndSoundsBecomePlaceholders() {
        assertEquals(List.of("img:cat.jpg", "cat"), text("<img src=\"cat.jpg\"> cat"));
        assertEquals(List.of("[image] cat"), text("<img src=\"https://example.com/cat.jpg\"> cat"));
        assertEquals(List.of("[image] cat"), text("<img alt=\"\"> cat"));
        assertEquals(List.of("♪ word"), text("[sound:word_123.mp3] word"));
        assertEquals(List.of("word ♪"), text("word [anki:play:a:0]"));
    }

    @Test
    void entitiesAreDecoded() {
        assertEquals(List.of("a & b < c \"d\" é 😀 →"),
                text("a &amp; b &lt; c &quot;d&quot; &#233; &#x1F600; &rarr;"));
        assertEquals(List.of("x y"), text("x&nbsp;y"));
        assertEquals(List.of("&bogus; stays"), text("&bogus; stays"));
    }

    @Test
    void listsGetBullets() {
        assertEquals(List.of("• one", "• two"), text("<ul><li>one</li><li>two</ul>"));
    }

    @Test
    void attributesWithAngleBracketsAndQuotes() {
        assertEquals(List.of("ok"), text("<div data-x=\"a > b\" title='it\"s'>ok</div>"));
    }

    @Test
    void strayAngleBracketsAndClosingTagsAreText() {
        assertEquals(List.of("1 < 2 and 3 > 2"), text("1 < 2 and 3 > 2</span></div>"));
    }

    @Test
    void detailsAndSummaryAreShown() {
        assertEquals(List.of("More", "hidden note"),
                text("<details><summary>More</summary>hidden note</details>"));
        assertTrue(runWith("<details><summary>More</summary>x</details>", "More").style().bold());
    }

    @Test
    void adjacentRunsWithTheSameStyleMerge() {
        Line line = CardHtml.parse("<span>a</span><span>b</span>").get(0);
        assertEquals(1, line.runs().size());
        assertEquals("ab", line.runs().get(0).text());
    }

    @Test
    void emptyAndNullGiveNoLines() {
        assertEquals(List.of(), CardHtml.parse(""));
        assertEquals(List.of(), CardHtml.parse(null));
        assertEquals(List.of(), CardHtml.parse("<div> </div><br>"));
    }

    @Test
    void parseColorHandlesTheFormatsAnkiUses() {
        assertEquals(0xFFFFFF, CardHtml.parseColor("#fff"));
        assertEquals(0x123456, CardHtml.parseColor("#123456ff"));
        assertEquals(0x00FFFF, CardHtml.parseColor("Cyan"));
        assertEquals(-1, CardHtml.parseColor("#12"));
        assertEquals(-1, CardHtml.parseColor("inherit"));
    }

    @Test
    void imagesKeepTheirFileAndSize() {
        CardHtml.Image image = CardHtml.parse("a<img src=\"my%20cat+dog.jpg\" width=\"120px\" height=\"50%\">b").get(1).image();
        assertEquals(new CardHtml.Image("my cat+dog.jpg", 120, -1), image);
    }

    @Test
    void directionMarksAreDropped() {
        assertEquals(List.of("10m"), text("⁨10⁩m"));
        assertEquals("<10m", CardHtml.stripDirectionMarks("<⁨10⁩m"));
    }

    @Test
    void detectsAudio() {
        assertTrue(CardHtml.hasAudio("word [sound:a.mp3]"));
        assertTrue(CardHtml.hasAudio("<div>[anki:play:q:0]</div>"));
        assertFalse(CardHtml.hasAudio("<img src=\"a.jpg\"> no sound"));
        assertFalse(CardHtml.hasAudio(null));
    }

    // ---- stylesheets (Anki puts the note type's CSS in a <style> block at the top) ----

    /** Anki's default note type CSS, as a card renders it. */
    private static final String DEFAULT_CSS = "<style>.card {\n font-family: arial;\n font-size: 20px;\n"
            + " text-align: center;\n color: black;\n background-color: white;\n}\n</style>";

    private static List<Align> aligns(String html) {
        return CardHtml.parse(html).stream().map(Line::align).toList();
    }

    @Test
    void alignmentFollowsTheCardAndItsBlocks() {
        assertEquals(List.of(Align.CENTER), aligns("plain field"), "no stylesheet: centred, as before");
        assertEquals(List.of(Align.LEFT), aligns("<style>b { color: red }</style>text"),
                "a stylesheet without text-align: left, like a browser");
        assertEquals(List.of(Align.CENTER), aligns(DEFAULT_CSS + "text"));
        assertEquals(List.of(Align.CENTER, Align.LEFT, Align.RIGHT, Align.CENTER),
                aligns(DEFAULT_CSS + "front<div style='text-align: left'>left</div>"
                        + "<p align=right>right</p>after"));
        assertEquals(List.of(Align.LEFT, Align.CENTER), aligns("<style>.card{text-align:left}</style>"
                + "a<center>b</center>"));
        assertEquals(List.of(Align.RIGHT), aligns("<style>.card{text-align:center} .meaning{text-align:end}</style>"
                + "<div class=meaning>m</div>"));
        assertEquals(List.of(Align.LEFT), aligns(DEFAULT_CSS + "<div style='text-align:left'><span>x</span></div>"),
                "inline elements inherit their block's alignment");
    }

    @Test
    void lineAlignmentIsWhereItsTextStarted() {
        List<Line> lines = CardHtml.parse("<style>.card{text-align:left}</style>"
                + "<div style='text-align:right'>right</div>after");
        assertEquals(Align.RIGHT, lines.get(0).align());
        assertEquals(Align.LEFT, lines.get(1).align());
    }

    @Test
    void stylesheetRulesStyleText() {
        String css = "<style>/* This part defines the bold color. */\nb { color: #5586cd }\n"
                + ".hint { font-style: italic; color: rgb(200, 0, 0) }\nspan.word { font-weight: bold }\n"
                + ".card b.plain { font-weight: normal }\n.secret { display: none }\n"
                + "div > b { color: #111 }\nb:hover { color: #222 }\n@media (max-width: 10px) { b { color: #333 } }</style>";
        assertEquals(0x5586CD, runWith(css + "<b>bold</b>", "bold").style().color(),
                "rules with combinators, pseudo-classes or inside @media are ignored");
        assertTrue(runWith(css + "<span class='x hint'>hint</span>", "hint").style().italic());
        assertEquals(0xC80000, runWith(css + "<span class='x hint'>hint</span>", "hint").style().color());
        assertTrue(runWith(css + "<span class=word>w</span>", "w").style().bold());
        assertFalse(runWith(css + "<div class=word>dw</div>", "dw").style().bold(), "span.word is only for spans");
        assertFalse(runWith(css + "<b class=plain>p</b>", "p").style().bold(), "font-weight: normal undoes <b>");
        assertEquals(List.of("shown"), text(css + "shown<div class=secret>hidden</div>"));
        assertEquals(0x00FF00, runWith(css + "<b style='color: lime'>inline</b>", "inline").style().color(),
                "inline styles beat the stylesheet");
    }

    @Test
    void nightModeRulesWin() {
        String css = "<style>.cloze { font-weight: bold; color: blue; }\n"
                + ".nightMode .cloze { color: lightblue; }</style>";
        assertEquals(0xADD8E6, runWith(css + "<span class=cloze>[...]</span>", "[...]").style().color());
        assertEquals(0xFF0000, runWith("<style>.night_mode b { color: red } b { color: black }</style><b>x</b>", "x")
                .style().color(), "a night-mode rule beats a later plain one");
    }

    @Test
    void backgroundFollowsNightMode() {
        assertEquals(-1, CardHtml.parseCard(DEFAULT_CSS + "x").background(), "Anki's default white is ignored");
        assertEquals(0x000000, CardHtml.parseCard(DEFAULT_CSS + "x").color(),
                "the colour is passed on; the screen checks it against the background");
        assertEquals(0x1E1E2E, CardHtml.parseCard("<style>.card { background-color: #1e1e2e; color: #cdd6f4 }</style>x")
                .background(), "a dark background is kept");
        assertEquals(0xCDD6F4, CardHtml.parseCard("<style>.card { background: #1e1e2e; color: #cdd6f4 }</style>x").color());
        CardHtml.Card night = CardHtml.parseCard("<style>.card { background: white; color: black }\n"
                + ".card.nightMode { background: #2f2f31; color: #eee }</style>x");
        assertEquals(0x2F2F31, night.background());
        assertEquals(0xEEEEEE, night.color());
        assertEquals(0x303030, CardHtml.parseCard("<style>.nightMode { background-color: #303030 }</style>x")
                .background(), "a rule on the night-mode root styles the card");
        assertEquals(-1, CardHtml.parseCard("<style>.card { background: url(a.png) }</style>x").background());
    }

    @Test
    void contrastAndLuminance() {
        assertEquals(21.0, CardHtml.contrast(0x000000, 0xFFFFFF), 0.01);
        assertEquals(1.0, CardHtml.contrast(0x777777, 0x777777), 0.01);
        assertTrue(CardHtml.luminance(0xFFFFFF) > 0.99);
    }

    // ---- MathJax ----

    @Test
    void mathJaxSourceIsKeptAsText() {
        Run inline = runWith("Area: \\(\\pi r^2\\) units", "pi");
        assertTrue(inline.style().math());
        assertEquals("\\pi r^2", inline.text());
        assertEquals(List.of("Area: \\pi r^2 units"), text("Area: \\(\\pi r^2\\) units"));
        assertFalse(runWith("Area: \\(\\pi r^2\\) units", "units").style().math());
        assertEquals(List.of("Solve", "x = \\frac{1}{2}", "for x"), text("Solve \\[x = \\frac{1}{2}\\] for x"),
                "display maths gets its own line");
        assertTrue(runWith("\\(x^<b>2</b>\\)", "2").style().math(), "a formula can span tags");
        assertTrue(runWith("\\(x^<b>2</b>\\)", "2").style().bold());
        assertEquals(List.of("a \\) b \\]"), text("a \\) b \\]"), "stray closing delimiters stay");
        assertEquals("x \\[y\\] z", runWith("\\(x \\[y\\] z\\)", "x").text(),
                "a display delimiter inside inline maths is part of the formula");
    }
}
