package dev.ankicraft.render;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The parts of a note type's stylesheet that a game screen can use. Anki puts the stylesheet in a
 * {@code <style>} block at the top of every card it renders.
 *
 * <p>Only simple selectors count: a tag ({@code b}), a class ({@code .cloze}) or both
 * ({@code span.hint}), plus {@code .card} for the card as a whole, optionally after
 * {@code .card}, {@code html} or {@code body}. Other combinators and pseudo-classes are ignored.
 * Night-mode rules count too: the game screen is dark, so a
 * rule like {@code .nightMode .cloze} or {@code .card.night_mode} applies to its target and wins
 * over the plain rule.
 */
final class CardCss {
    static final CardCss EMPTY = new CardCss(List.of(), false);

    private static final Pattern STYLE_BLOCK = Pattern.compile("<style[^>]*>(.*?)(?:</style\\s*>|$)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern AT_RULE = Pattern.compile("@[^{;]*(?:;|\\{(?:[^{}]*\\{[^}]*\\})*[^{}]*\\})");
    private static final Pattern RULE = Pattern.compile("([^{}]+)\\{([^}]*)\\}");
    private static final Pattern SIMPLE = Pattern.compile("([a-z][a-z0-9-]*)?((?:\\.[a-zA-Z_][\\w-]*)*)");
    private static final Pattern NIGHT = Pattern.compile("\\.(?:nightMode|night_mode|night-mode)\\b");

    /** One selector's declarations. {@code tag} or {@code classes} may be empty, not both. */
    private record Rule(String tag, List<String> classes, boolean night, Map<String, String> declarations) {
        boolean matches(String name, List<String> elementClasses) {
            return (tag.isEmpty() || tag.equals(name)) && elementClasses.containsAll(classes);
        }

        int specificity() {
            return (night ? 1000 : 0) + classes.size() * 10 + (tag.isEmpty() ? 0 : 1);
        }
    }

    private final List<Rule> rules;
    private final boolean present;

    private CardCss(List<Rule> rules, boolean present) {
        this.rules = rules;
        this.present = present;
    }

    /** Reads every {@code <style>} block in the card's HTML. */
    static CardCss from(String html) {
        Matcher block = STYLE_BLOCK.matcher(html);
        List<Rule> rules = new ArrayList<>();
        boolean present = false;
        while (block.find()) {
            present = true;
            String css = AT_RULE.matcher(COMMENT.matcher(block.group(1)).replaceAll(" ")).replaceAll(" ");
            Matcher rule = RULE.matcher(css);
            while (rule.find()) {
                Map<String, String> declarations = declarations(rule.group(2));
                if (declarations.isEmpty()) {
                    continue;
                }
                for (String selector : rule.group(1).split(",")) {
                    Rule parsed = selector(selector.trim(), declarations);
                    if (parsed != null) {
                        rules.add(parsed);
                    }
                }
            }
        }
        return present ? new CardCss(List.copyOf(rules), true) : EMPTY;
    }

    /** Whether the card had a stylesheet at all (even one with nothing this understands). */
    boolean present() {
        return present;
    }

    /**
     * The declarations that apply to an element, least specific first, so a caller applying them in
     * order ends up with the winning values. Inline styles go on top of these.
     */
    List<Map<String, String>> forElement(String name, List<String> classes) {
        return rules.stream()
                .filter(r -> r.matches(name, classes))
                .sorted((a, b) -> Integer.compare(a.specificity(), b.specificity())) // stable: source order breaks ties
                .map(Rule::declarations)
                .toList();
    }

    /** A property of the card itself ({@code .card}), or null. */
    String card(String property) {
        String value = null;
        for (Map<String, String> declarations : forElement("", List.of("card"))) {
            value = declarations.getOrDefault(property, value);
        }
        return value;
    }

    /** A property set only by a night-mode {@code .card} rule, or null. */
    String nightCard(String property) {
        String value = null;
        for (Rule rule : rules) {
            if (rule.night() && rule.tag().isEmpty() && rule.classes().equals(List.of("card"))) {
                value = rule.declarations().getOrDefault(property, value);
            }
        }
        return value;
    }

    static Map<String, String> declarations(String block) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String declaration : block.split(";")) {
            int colon = declaration.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String property = declaration.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = declaration.substring(colon + 1).replace("!important", "").trim()
                    .toLowerCase(Locale.ROOT);
            if (!property.isEmpty() && !value.isEmpty()) {
                out.put(property, value);
            }
        }
        return out;
    }

    /** A selector this understands, or null. */
    private static Rule selector(String selector, Map<String, String> declarations) {
        boolean night = NIGHT.matcher(selector).find();
        if (night) {
            // ".nightMode .cloze", ".night_mode.card", "html.night-mode b": keep what's left.
            selector = NIGHT.matcher(selector).replaceAll("").trim();
            if (selector.isEmpty() || selector.equals("html") || selector.equals("body")) {
                selector = ".card"; // a rule on the night-mode root styles the card
            }
        }
        // ".card b" is just "b": everything on screen is inside the card.
        int space = selector.lastIndexOf(' ');
        if (space >= 0) {
            String ancestor = selector.substring(0, space).trim();
            if (!ancestor.equals("html") && !ancestor.equals("body") && !ancestor.equals(".card")) {
                return null;
            }
            selector = selector.substring(space + 1);
        }
        Matcher m = SIMPLE.matcher(selector);
        if (selector.isEmpty() || !m.matches()) {
            return null;
        }
        String tag = m.group(1) == null ? "" : m.group(1).toLowerCase(Locale.ROOT);
        List<String> classes = new ArrayList<>();
        for (String c : m.group(2).split("\\.")) {
            if (!c.isEmpty()) {
                classes.add(c);
            }
        }
        if (tag.isEmpty() && classes.isEmpty()) {
            return null;
        }
        return new Rule(tag, List.copyOf(classes), night, declarations);
    }
}
