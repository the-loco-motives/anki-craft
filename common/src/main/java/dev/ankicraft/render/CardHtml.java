package dev.ankicraft.render;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the HTML Anki renders for a card into lines of styled text that a game screen can draw.
 * It is deliberately lenient: unclosed tags, stray {@code <} and unknown entities are all fine.
 * Scripts, styles, SVG and anything hidden are dropped; images and sounds become placeholders;
 * furigana ({@code <ruby>}) becomes "base(reading)".
 */
public final class CardHtml {
    /**
     * How a run of text looks. {@code color} is 0xRRGGBB, or -1 for the default. {@code math} marks
     * MathJax source ({@code \(...\)} or {@code \[...\]}), shown as text since it can't be typeset.
     */
    public record RunStyle(boolean bold, boolean italic, boolean underline, boolean strikethrough,
                           int color, boolean dim, boolean cloze, boolean math) {
        public static final RunStyle PLAIN = new RunStyle(false, false, false, false, -1, false, false, false);

        RunStyle withBold() { return new RunStyle(true, italic, underline, strikethrough, color, dim, cloze, math); }
        RunStyle withItalic() { return new RunStyle(bold, true, underline, strikethrough, color, dim, cloze, math); }
        RunStyle withUnderline() { return new RunStyle(bold, italic, true, strikethrough, color, dim, cloze, math); }
        RunStyle withStrikethrough() { return new RunStyle(bold, italic, underline, true, color, dim, cloze, math); }
        RunStyle withColor(int rgb) { return new RunStyle(bold, italic, underline, strikethrough, rgb, dim, cloze, math); }
        RunStyle withDim() { return new RunStyle(bold, italic, underline, strikethrough, color, true, cloze, math); }
        RunStyle withCloze() { return new RunStyle(bold, italic, underline, strikethrough, color, dim, true, math); }
        RunStyle withMath() { return new RunStyle(bold, italic, underline, strikethrough, color, dim, cloze, true); }
        /** Undoes bold set by the stylesheet ({@code font-weight: normal}). */
        RunStyle withoutBold() { return new RunStyle(false, italic, underline, strikethrough, color, dim, cloze, math); }
    }

    /** How a line sits in the card's width. */
    public enum Align { LEFT, CENTER, RIGHT }

    public record Run(String text, RunStyle style) {}

    /**
     * A picture from Anki's media folder. {@code width} and {@code height} are what the HTML asked
     * for, in CSS pixels, or -1 when it didn't say.
     */
    public record Image(String file, int width, int height) {}

    /** One line of text, a horizontal rule when {@code separator} is set, or an image when {@code image} is. */
    public record Line(List<Run> runs, boolean separator, Image image, Align align) {
        public Line {
            runs = List.copyOf(runs);
        }

        public Line(List<Run> runs, boolean separator) {
            this(runs, separator, null, Align.CENTER);
        }

        public String plainText() {
            StringBuilder sb = new StringBuilder();
            runs.forEach(r -> sb.append(r.text()));
            return sb.toString();
        }

        public boolean isBlank() {
            return !separator && image == null && plainText().isBlank();
        }
    }

    public static final String IMAGE_PLACEHOLDER = "[image]";
    public static final String SOUND_PLACEHOLDER = "♪";

    private static final Set<String> VOID = Set.of("br", "img", "hr", "input", "meta", "link", "source",
            "wbr", "area", "col", "embed", "track", "param", "base");
    /** Elements whose content is never shown. */
    private static final Set<String> SKIP = Set.of("script", "style", "template", "svg", "head", "title",
            "noscript", "button", "select", "textarea", "dialog", "iframe", "object", "audio", "video", "rp",
            "canvas", "math");
    /** Elements whose content is raw text, so a {@code <} inside doesn't start a tag. */
    private static final Set<String> RAW_TEXT = Set.of("script", "style", "textarea", "title");
    private static final Set<String> BLOCK = Set.of("div", "p", "ul", "ol", "li", "h1", "h2", "h3", "h4",
            "h5", "h6", "table", "tr", "section", "header", "footer", "main", "article", "aside", "nav",
            "details", "summary", "blockquote", "dl", "dt", "dd", "center", "figure", "figcaption", "pre",
            "form", "fieldset", "address");
    /** {@code [sound:file.mp3]} in fields, and {@code [anki:play:a:0]}, which Anki renders it as. */
    private static final Pattern SOUND = Pattern.compile("\\[(?:sound|anki:play):[^\\]]*\\]");
    /** Invisible direction marks; Anki wraps interval labels in them, and Minecraft's font draws them as boxes. */
    private static final Pattern DIRECTION_MARKS = Pattern.compile("[\u200E\u200F\u202A-\u202E\u2066-\u2069]");
    /** MathJax's delimiters: {@code \(} {@code \)} inline, {@code \[} {@code \]} display. */
    private static final Pattern MATH_DELIMITER = Pattern.compile("\\\\[()\\[\\]]");
    private static final Pattern ENTITY = Pattern.compile("&(#[0-9]+|#[xX][0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]*);");
    private static final Map<String, String> NAMED_ENTITIES = Map.ofEntries(
            Map.entry("nbsp", " "), Map.entry("amp", "&"), Map.entry("lt", "<"), Map.entry("gt", ">"),
            Map.entry("quot", "\""), Map.entry("apos", "'"), Map.entry("hellip", "…"), Map.entry("mdash", "—"),
            Map.entry("ndash", "–"), Map.entry("rarr", "→"), Map.entry("larr", "←"), Map.entry("uarr", "↑"),
            Map.entry("darr", "↓"), Map.entry("middot", "·"), Map.entry("bull", "•"), Map.entry("times", "×"),
            Map.entry("divide", "÷"), Map.entry("deg", "°"), Map.entry("copy", "©"), Map.entry("reg", "®"),
            Map.entry("lsquo", "‘"), Map.entry("rsquo", "’"), Map.entry("ldquo", "“"), Map.entry("rdquo", "”"),
            Map.entry("laquo", "«"), Map.entry("raquo", "»"), Map.entry("thinsp", " "), Map.entry("ensp", " "),
            Map.entry("emsp", " "), Map.entry("zwj", ""), Map.entry("zwnj", ""), Map.entry("shy", ""));
    private static final Map<String, Integer> NAMED_COLORS = Map.ofEntries(
            Map.entry("black", 0x000000), Map.entry("white", 0xFFFFFF), Map.entry("red", 0xFF0000),
            Map.entry("green", 0x008000), Map.entry("blue", 0x0000FF), Map.entry("yellow", 0xFFFF00),
            Map.entry("orange", 0xFFA500), Map.entry("purple", 0x800080), Map.entry("gray", 0x808080),
            Map.entry("grey", 0x808080), Map.entry("pink", 0xFFC0CB), Map.entry("brown", 0xA52A2A),
            Map.entry("cyan", 0x00FFFF), Map.entry("aqua", 0x00FFFF), Map.entry("magenta", 0xFF00FF),
            Map.entry("fuchsia", 0xFF00FF), Map.entry("lime", 0x00FF00), Map.entry("navy", 0x000080),
            Map.entry("teal", 0x008080), Map.entry("maroon", 0x800000), Map.entry("olive", 0x808000),
            Map.entry("silver", 0xC0C0C0), Map.entry("gold", 0xFFD700), Map.entry("darkred", 0x8B0000),
            Map.entry("darkgreen", 0x006400), Map.entry("darkblue", 0x00008B), Map.entry("lightblue", 0xADD8E6),
            Map.entry("lightgreen", 0x90EE90), Map.entry("crimson", 0xDC143C), Map.entry("tomato", 0xFF6347));

    /**
     * A parsed card. {@code background} is a colour to draw behind it, or -1 for the screen's own
     * dark panel; {@code color} is the default text colour, or -1 for white. Both come from the
     * note type's stylesheet, and only when they suit a dark screen (see {@link #parseCard}).
     */
    public record Card(List<Line> lines, int background, int color) {}

    private CardHtml() {}

    public static List<Line> parse(String html) {
        return parseCard(html).lines();
    }

    /**
     * Parses a card, using its stylesheet. The game screen is dark, so the card is shown the way
     * Anki's night mode shows it: a background from a night-mode rule is used, a plain
     * {@code .card} background only when it is dark itself (Anki's default white is ignored), and
     * text colours are left to the caller to check against whatever background ends up behind them.
     */
    public static Card parseCard(String html) {
        String source = html == null ? "" : html;
        CardCss css = CardCss.from(source);
        int background = parseColor(css.nightCard("background-color"));
        if (background < 0) {
            background = parseColor(css.nightCard("background"));
        }
        if (background < 0) {
            int plain = parseColor(css.card("background-color"));
            if (plain < 0) {
                plain = parseColor(css.card("background"));
            }
            background = plain >= 0 && luminance(plain) < 0.2 ? plain : -1;
        }
        // No stylesheet (a bare field): centre, as the screen always has. With one, follow it like
        // a browser would, where text starts on the left unless the CSS says otherwise.
        Align align = css.present() ? Align.LEFT : Align.CENTER;
        Align cardAlign = align(css.card("text-align"));
        if (cardAlign != null) {
            align = cardAlign;
        }
        List<Line> lines = new Parser(source, css, align).run();
        return new Card(lines, background, parseColor(css.card("color")));
    }

    /** Relative luminance, 0 (black) to 1 (white), as WCAG defines it. */
    public static double luminance(int rgb) {
        return 0.2126 * channel(rgb >> 16) + 0.7152 * channel(rgb >> 8) + 0.0722 * channel(rgb);
    }

    /** WCAG contrast ratio between two colours, 1 (none) to 21 (black on white). */
    public static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double channel(int value) {
        double c = (value & 0xFF) / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** A CSS {@code text-align} value, or null if it isn't one this understands. */
    static Align align(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "left", "start", "justify" -> Align.LEFT;
            case "center", "-webkit-center", "-moz-center", "middle" -> Align.CENTER;
            case "right", "end" -> Align.RIGHT;
            default -> null;
        };
    }

    /** An open element and what it changes for its content. */
    private record Frame(String name, RunStyle style, boolean skip, boolean block, StringBuilder rubyText,
                         Align align) {}

    private static final class Parser {
        private final String html;
        private final CardCss css;
        private final Align cardAlign;
        private final Deque<Frame> stack = new ArrayDeque<>();
        private final List<Line> lines = new ArrayList<>();
        private List<Run> current = new ArrayList<>();
        /** The alignment of the line being built, taken when its first text arrives. */
        private Align currentAlign;
        /** Inside MathJax delimiters: {@code \(} (inline) or {@code \[} (display), else null. */
        private String math;
        private int pos;

        Parser(String html, CardCss css, Align cardAlign) {
            this.html = html;
            this.css = css;
            this.cardAlign = cardAlign;
        }

        List<Line> run() {
            while (pos < html.length()) {
                int lt = html.indexOf('<', pos);
                if (lt < 0) {
                    text(html.substring(pos));
                    break;
                }
                if (lt > pos) {
                    text(html.substring(pos, lt));
                }
                pos = lt;
                if (html.startsWith("<!--", pos)) {
                    int end = html.indexOf("-->", pos + 4);
                    pos = end < 0 ? html.length() : end + 3;
                } else if (html.startsWith("<!", pos) || html.startsWith("<?", pos)) {
                    int end = html.indexOf('>', pos);
                    pos = end < 0 ? html.length() : end + 1;
                } else if (!tag()) {
                    text("<");
                    pos++;
                }
            }
            endLine(false);
            return tidy(lines);
        }

        /** Parses a tag at {@code pos}. False if it isn't one (a stray '<'). */
        private boolean tag() {
            int i = pos + 1;
            boolean closing = i < html.length() && html.charAt(i) == '/';
            if (closing) {
                i++;
            }
            int nameStart = i;
            while (i < html.length() && (Character.isLetterOrDigit(html.charAt(i)) || html.charAt(i) == '-'
                    || html.charAt(i) == ':')) {
                i++;
            }
            if (i == nameStart || !Character.isLetter(html.charAt(nameStart))) {
                return false;
            }
            String name = html.substring(nameStart, i).toLowerCase(Locale.ROOT);
            Map<String, String> attrs = new HashMap<>();
            boolean selfClosing = false;
            // Attributes, up to the closing '>', respecting quotes.
            while (i < html.length() && html.charAt(i) != '>') {
                char c = html.charAt(i);
                if (c == '/' && i + 1 < html.length() && html.charAt(i + 1) == '>') {
                    selfClosing = true;
                    i++;
                    continue;
                }
                if (Character.isWhitespace(c) || c == '/') {
                    i++;
                    continue;
                }
                int keyStart = i;
                while (i < html.length() && !Character.isWhitespace(html.charAt(i)) && html.charAt(i) != '='
                        && html.charAt(i) != '>' && !(html.charAt(i) == '/' && i + 1 < html.length()
                        && html.charAt(i + 1) == '>')) {
                    i++;
                }
                String key = html.substring(keyStart, i).toLowerCase(Locale.ROOT);
                while (i < html.length() && Character.isWhitespace(html.charAt(i))) {
                    i++;
                }
                String value = "";
                if (i < html.length() && html.charAt(i) == '=') {
                    i++;
                    while (i < html.length() && Character.isWhitespace(html.charAt(i))) {
                        i++;
                    }
                    if (i < html.length() && (html.charAt(i) == '"' || html.charAt(i) == '\'')) {
                        char quote = html.charAt(i);
                        int end = html.indexOf(quote, i + 1);
                        end = end < 0 ? html.length() : end;
                        value = html.substring(i + 1, end);
                        i = Math.min(end + 1, html.length());
                    } else {
                        int valueStart = i;
                        while (i < html.length() && !Character.isWhitespace(html.charAt(i)) && html.charAt(i) != '>') {
                            i++;
                        }
                        value = html.substring(valueStart, i);
                    }
                }
                if (!key.isEmpty()) {
                    attrs.putIfAbsent(key, decodeEntities(value));
                }
            }
            pos = Math.min(i + 1, html.length());
            if (closing) {
                close(name);
            } else {
                open(name, attrs, selfClosing);
            }
            return true;
        }

        private Frame top() {
            return stack.peek();
        }

        private boolean skipping() {
            Frame top = stack.peek();
            return top != null && top.skip();
        }

        private RunStyle style() {
            Frame top = stack.peek();
            RunStyle style = top == null ? RunStyle.PLAIN : top.style();
            return math != null ? style.withMath() : style;
        }

        private Align align() {
            Frame top = stack.peek();
            return top == null ? cardAlign : top.align();
        }

        private void open(String name, Map<String, String> attrs, boolean selfClosing) {
            boolean skip = skipping();
            if (!skip) {
                switch (name) {
                    case "br" -> endLine(true);
                    case "hr" -> {
                        endLine(false);
                        lines.add(new Line(List.of(), true, null, align()));
                    }
                    case "img" -> image(attrs);
                    case "td", "th" -> append(" ", style());
                    default -> {
                    }
                }
            }
            if (RAW_TEXT.contains(name) && !selfClosing) {
                // Jump over the raw content: a '<' inside a script must not start a tag.
                int end = indexOfIgnoreCase(html, "</" + name, pos);
                pos = end < 0 ? html.length() : end;
                return;
            }
            if (VOID.contains(name) || selfClosing) {
                return;
            }
            boolean block = BLOCK.contains(name);
            List<Map<String, String>> rules = css.forElement(name, classes(attrs));
            boolean hidden = attrs.containsKey("hidden") || isDisplayNone(attrs.get("style"))
                    || rules.stream().anyMatch(CardHtml::hides);
            skip = skip || SKIP.contains(name) || hidden;
            if (block && !skip) {
                endLine(false);
            }
            RunStyle style = styleFor(name, attrs, rules, top() == null ? RunStyle.PLAIN : top().style());
            StringBuilder ruby = name.equals("rt") ? new StringBuilder() : null;
            Align align = block ? alignFor(name, attrs, rules, align()) : align();
            stack.push(new Frame(name, style, skip, block, ruby, align));
            if (!skip && name.equals("li")) {
                append("• ", style);
            }
        }

        private void close(String name) {
            boolean open = stack.stream().anyMatch(f -> f.name().equals(name));
            if (!open) {
                return; // a stray closing tag
            }
            while (!stack.isEmpty()) {
                Frame frame = stack.pop();
                finish(frame);
                if (frame.name().equals(name)) {
                    break;
                }
            }
        }

        /** Runs when an element ends (explicitly, or because an ancestor closed). */
        private void finish(Frame frame) {
            if (frame.skip() && !frame.name().equals("rt")) {
                return;
            }
            if (frame.rubyText() != null) {
                String reading = collapse(frame.rubyText().toString()).trim();
                if (!reading.isEmpty() && !skipping()) {
                    append("(" + reading + ")", frame.style());
                }
                return;
            }
            if (frame.block() && !frame.skip()) {
                endLine(false);
            }
        }

        private void text(String raw) {
            if (skipping() || raw.isEmpty()) {
                return;
            }
            String text = SOUND.matcher(stripDirectionMarks(decodeEntities(raw))).replaceAll(SOUND_PLACEHOLDER);
            // Furigana goes into the open <rt> instead of the line.
            for (Frame f : stack) {
                if (f.rubyText() != null) {
                    f.rubyText().append(text);
                    return;
                }
                if (f.block()) {
                    break;
                }
            }
            // MathJax source: the delimiters go, the formula is kept as text, and display maths
            // (\[...\]) gets a line of its own. A formula may span several tags.
            int from = 0;
            Matcher delimiter = MATH_DELIMITER.matcher(text);
            while (delimiter.find()) {
                String d = delimiter.group();
                boolean opens = d.equals("\\(") || d.equals("\\[");
                if (opens == (math != null) || !opens && !d.equals(math.equals("\\(") ? "\\)" : "\\]")) {
                    continue; // a stray or mismatched delimiter stays as text
                }
                append(collapse(text.substring(from, delimiter.start())), style());
                from = delimiter.end();
                boolean display = d.equals("\\[") || d.equals("\\]");
                if (display) {
                    endLine(false);
                }
                math = opens ? d : null;
            }
            append(collapse(text.substring(from)), style());
        }

        /**
         * A picture from the media folder gets a line of its own; anything else (a web address,
         * inline data, no source) stays a placeholder.
         */
        private void image(Map<String, String> attrs) {
            String src = attrs.getOrDefault("src", "").trim();
            String lower = src.toLowerCase(Locale.ROOT);
            if (src.isEmpty() || lower.contains("://") || lower.startsWith("data:") || lower.startsWith("//")) {
                append(IMAGE_PLACEHOLDER, style().withDim());
                return;
            }
            endLine(false);
            Align align = alignFor("img", attrs, css.forElement("img", classes(attrs)), align());
            lines.add(new Line(List.of(), false, new Image(percentDecode(src), pixels(attrs.get("width")),
                    pixels(attrs.get("height"))), align));
        }

        private void append(String text, RunStyle style) {
            if (text.isEmpty()) {
                return;
            }
            if (current.isEmpty() || endsWithSpace()) {
                text = current.isEmpty() ? stripLeading(text) : (text.startsWith(" ") ? text.substring(1) : text);
                if (text.isEmpty()) {
                    return;
                }
            }
            if (current.isEmpty()) {
                currentAlign = align();
            }
            if (!current.isEmpty() && current.get(current.size() - 1).style().equals(style)) {
                Run last = current.remove(current.size() - 1);
                current.add(new Run(last.text() + text, style));
            } else {
                current.add(new Run(text, style));
            }
        }

        private boolean endsWithSpace() {
            if (current.isEmpty()) {
                return false;
            }
            String last = current.get(current.size() - 1).text();
            return last.endsWith(" ");
        }

        /**
         * Ends the current line. A hard break ({@code <br>}) always does, which can leave a blank
         * line; a soft one (a block boundary) only when the line has text.
         */
        private void endLine(boolean hard) {
            trimTrailing();
            if (!current.isEmpty()) {
                lines.add(new Line(current, false, null, currentAlign));
                current = new ArrayList<>();
            } else if (hard) {
                lines.add(new Line(List.of(), false, null, align()));
            }
        }

        private void trimTrailing() {
            while (!current.isEmpty()) {
                Run last = current.get(current.size() - 1);
                String trimmed = last.text().stripTrailing();
                if (trimmed.isEmpty()) {
                    current.remove(current.size() - 1);
                } else {
                    current.set(current.size() - 1, new Run(trimmed, last.style()));
                    break;
                }
            }
        }
    }

    private static List<String> classes(Map<String, String> attrs) {
        String classes = attrs.get("class");
        return classes == null || classes.isBlank() ? List.of() : List.of(classes.trim().split("\\s+"));
    }

    private static boolean hides(Map<String, String> declarations) {
        return "none".equals(declarations.get("display")) || "hidden".equals(declarations.get("visibility"));
    }

    /**
     * A block's (or image's) alignment: the {@code <center>} tag or an {@code align} attribute,
     * then the stylesheet's rules, then the inline style. Otherwise it inherits.
     */
    private static Align alignFor(String name, Map<String, String> attrs, List<Map<String, String>> rules,
                                  Align parent) {
        Align align = name.equals("center") ? Align.CENTER : parent;
        Align attribute = align(attrs.get("align"));
        align = attribute != null ? attribute : align;
        List<Map<String, String>> all = new ArrayList<>(rules);
        if (attrs.get("style") != null) {
            all.add(CardCss.declarations(attrs.get("style")));
        }
        for (Map<String, String> declarations : all) {
            Align a = align(declarations.get("text-align"));
            align = a != null ? a : align;
        }
        return align;
    }

    private static RunStyle styleFor(String name, Map<String, String> attrs, List<Map<String, String>> rules,
                                     RunStyle parent) {
        RunStyle style = parent;
        switch (name) {
            case "b", "strong", "th", "h1", "h2", "h3", "h4", "h5", "h6", "summary", "dt" -> style = style.withBold();
            case "i", "em", "cite", "dfn", "var" -> style = style.withItalic();
            case "u", "ins" -> style = style.withUnderline();
            case "s", "strike", "del" -> style = style.withStrikethrough();
            case "rt" -> style = style.withDim();
            case "font" -> {
                int color = parseColor(attrs.get("color"));
                if (color >= 0) {
                    style = style.withColor(color);
                }
            }
            default -> {
            }
        }
        String classes = attrs.get("class");
        if (classes != null) {
            for (String c : classes.trim().split("\\s+")) {
                if (c.equals("cloze")) {
                    style = style.withCloze();
                }
            }
        }
        // The stylesheet's rules, then the inline style on top.
        List<Map<String, String>> all = new ArrayList<>(rules);
        if (attrs.get("style") != null) {
            all.add(CardCss.declarations(attrs.get("style")));
        }
        for (Map<String, String> declarations : all) {
            for (Map.Entry<String, String> declaration : declarations.entrySet()) {
                String property = declaration.getKey();
                String value = declaration.getValue();
                switch (property) {
                    case "color" -> {
                        int color = parseColor(value);
                        if (color >= 0) {
                            style = style.withColor(color);
                        }
                    }
                    case "font-weight" -> {
                        if (value.equals("bold") || value.equals("bolder") || value.matches("[6-9]00")) {
                            style = style.withBold();
                        } else if (value.equals("normal") || value.equals("lighter") || value.matches("[1-5]00")) {
                            style = style.withoutBold();
                        }
                    }
                    case "font-style" -> {
                        if (value.equals("italic") || value.equals("oblique")) {
                            style = style.withItalic();
                        }
                    }
                    case "text-decoration", "text-decoration-line" -> {
                        if (value.contains("underline")) {
                            style = style.withUnderline();
                        }
                        if (value.contains("line-through")) {
                            style = style.withStrikethrough();
                        }
                    }
                    default -> {
                    }
                }
            }
        }
        return style;
    }

    private static boolean isDisplayNone(String css) {
        if (css == null) {
            return false;
        }
        String compact = css.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        return compact.contains("display:none") || compact.contains("visibility:hidden");
    }

    /** 0xRRGGBB, or -1 when the value isn't a colour this understands. */
    static int parseColor(String value) {
        if (value == null) {
            return -1;
        }
        String v = value.trim().toLowerCase(Locale.ROOT);
        try {
            if (v.startsWith("#")) {
                String hex = v.substring(1);
                if (hex.length() == 3 || hex.length() == 4) {
                    int r = Character.digit(hex.charAt(0), 16);
                    int g = Character.digit(hex.charAt(1), 16);
                    int b = Character.digit(hex.charAt(2), 16);
                    if (r < 0 || g < 0 || b < 0) {
                        return -1;
                    }
                    return (r * 17 << 16) | (g * 17 << 8) | (b * 17);
                }
                if (hex.length() == 6 || hex.length() == 8) {
                    return Integer.parseInt(hex.substring(0, 6), 16);
                }
                return -1;
            }
            Matcher rgb = Pattern.compile("rgba?\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)").matcher(v);
            if (rgb.lookingAt()) {
                int r = Math.min(255, Integer.parseInt(rgb.group(1)));
                int g = Math.min(255, Integer.parseInt(rgb.group(2)));
                int b = Math.min(255, Integer.parseInt(rgb.group(3)));
                return (r << 16) | (g << 8) | b;
            }
        } catch (NumberFormatException e) {
            return -1;
        }
        return NAMED_COLORS.getOrDefault(v, -1);
    }

    /** Whether the HTML has audio Anki would play: {@code [sound:…]} or {@code [anki:play:…]}. */
    public static boolean hasAudio(String html) {
        return html != null && SOUND.matcher(html).find();
    }

    /** Removes invisible direction marks, which the game's font can't draw. */
    public static String stripDirectionMarks(String text) {
        return DIRECTION_MARKS.matcher(text).replaceAll("");
    }

    /** "200" or "200px" as a number; -1 for anything else (percentages, "auto", missing). */
    private static int pixels(String value) {
        if (value == null) {
            return -1;
        }
        String v = value.trim().toLowerCase(Locale.ROOT);
        if (v.endsWith("px")) {
            v = v.substring(0, v.length() - 2).trim();
        }
        try {
            int n = (int) Math.round(Double.parseDouble(v));
            return n > 0 ? n : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Decodes %XX escapes as UTF-8, leaving '+' alone (it's a legal file name character). */
    static String percentDecode(String text) {
        if (text.indexOf('%') < 0) {
            return text;
        }
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '%' && i + 2 < text.length() && Character.digit(text.charAt(i + 1), 16) >= 0
                    && Character.digit(text.charAt(i + 2), 16) >= 0) {
                bytes.write(Integer.parseInt(text.substring(i + 1, i + 3), 16));
                i += 2;
            } else {
                byte[] b = String.valueOf(c).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                bytes.write(b, 0, b.length);
            }
        }
        return bytes.toString(java.nio.charset.StandardCharsets.UTF_8);
    }

    static String decodeEntities(String text) {
        if (text.indexOf('&') < 0) {
            return text;
        }
        Matcher m = ENTITY.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String name = m.group(1);
            String replacement;
            try {
                if (name.startsWith("#x") || name.startsWith("#X")) {
                    replacement = new String(Character.toChars(Integer.parseInt(name.substring(2), 16)));
                } else if (name.startsWith("#")) {
                    replacement = new String(Character.toChars(Integer.parseInt(name.substring(1))));
                } else {
                    replacement = NAMED_ENTITIES.getOrDefault(name.toLowerCase(Locale.ROOT), m.group());
                }
            } catch (IllegalArgumentException e) { // out-of-range code point
                replacement = m.group();
            }
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String collapse(String text) {
        return text.replaceAll("[\\s\\u00A0]+", " ");
    }

    private static String stripLeading(String text) {
        int i = 0;
        while (i < text.length() && text.charAt(i) == ' ') {
            i++;
        }
        return text.substring(i);
    }

    private static int indexOfIgnoreCase(String haystack, String needle, int from) {
        int n = needle.length();
        for (int i = from; i + n <= haystack.length(); i++) {
            if (haystack.regionMatches(true, i, needle, 0, n)) {
                return i;
            }
        }
        return -1;
    }

    /** Drops leading/trailing blank lines and squeezes runs of blank lines down to one. */
    private static List<Line> tidy(List<Line> lines) {
        List<Line> out = new ArrayList<>();
        for (Line line : lines) {
            boolean blank = line.isBlank();
            if (blank && (out.isEmpty() || out.get(out.size() - 1).isBlank())) {
                continue;
            }
            out.add(blank ? new Line(List.of(), false) : line);
        }
        while (!out.isEmpty() && out.get(out.size() - 1).isBlank()) {
            out.remove(out.size() - 1);
        }
        return out;
    }
}
