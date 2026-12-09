package dev.ankicraft.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
