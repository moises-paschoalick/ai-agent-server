package ai.agent.channels;

import ai.agent.channels.telegram.TelegramClient.Entity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * An answer with the formatting of WhatsApp, which has no entities: the marks go in the text. Each part is cut before
 * it is marked, so formatting that goes on in the next part is opened again there.
 */
final class WhatsAppText {

    /** Longest text of one message. */
    static final int MAX_TEXT = 4096;

    private WhatsAppText() {
    }

    static List<String> ofMarkdown(String markdown) {
        List<String> parts = new ArrayList<>();
        add(FormattedText.ofMarkdown(markdown), MAX_TEXT, parts);
        return parts;
    }

    static List<String> plain(String text) {
        return TextParts.of(text, MAX_TEXT);
    }

    /** The marks make a part longer: one that no longer fits is cut again, in smaller pieces. */
    private static void add(FormattedText text, int max, List<String> parts) {
        for (FormattedText piece : text.split(max)) {
            String marked = marked(piece);
            if (marked.length() <= MAX_TEXT) {
                parts.add(marked);
            } else if (piece.text().length() > 1) {
                add(piece, Math.max(1, Math.min(max, piece.text().length()) / 2), parts);
            } else {
                parts.addAll(plain(marked)); // a link longer than a message
            }
        }
    }

    private static String marked(FormattedText formatted) {
        String text = formatted.text();
        String[] opens = new String[text.length() + 1];
        String[] closes = new String[text.length() + 1];
        boolean[] code = new boolean[text.length() + 1];
        List<Entity> entities = formatted.entities();
        for (int i = 0; i < entities.size(); i++) {
            Entity e = entities.get(i);
            int start = e.offset();
            int end = e.offset() + e.length();
            switch (e.type()) {
                case "bold" -> eachLine(text, start, end, opens, closes, inside(entities, i) ? "" : "*");
                case "italic" -> eachLine(text, start, end, opens, closes, inside(entities, i) ? "" : "_");
                case "code", "pre" -> {
                    mark(text, start, end, opens, closes, e.type().equals("pre") ? "```" : "`");
                    Arrays.fill(code, start, end, true);
                }
                case "blockquote" -> {
                    for (int line = start; line < end; line = text.indexOf('\n', line) + 1) {
                        opens[line] = (opens[line] == null ? "" : opens[line]) + "> ";
                        if (text.indexOf('\n', line) < 0) {
                            break;
                        }
                    }
                }
                case "text_link" -> {
                    if (!text.substring(start, end).equals(e.url())) {
                        closes[end] = " (" + e.url() + ")" + (closes[end] == null ? "" : closes[end]);
                    }
                }
                default -> { }
            }
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i <= text.length(); i++) {
            out.append(closes[i] == null ? "" : closes[i]).append(opens[i] == null ? "" : opens[i]);
            if (i < text.length()) {
                // ~~strikethrough~~ is left in the text by the markdown parser; WhatsApp uses one
                boolean second = i > 0 && text.charAt(i) == '~' && text.charAt(i - 1) == '~' && !code[i] && !code[i - 1];
                if (!second) {
                    out.append(text.charAt(i));
                }
            }
        }
        return out.toString();
    }

    /** Bold in a heading in bold, for example: the marks would cancel each other. */
    private static boolean inside(List<Entity> entities, int index) {
        Entity e = entities.get(index);
        return entities.subList(0, index).stream().anyMatch(o -> o.type().equals(e.type())
                && o.offset() <= e.offset() && o.offset() + o.length() >= e.offset() + e.length());
    }

    /** WhatsApp does not format across lines. */
    private static void eachLine(String text, int start, int end, String[] opens, String[] closes, String mark) {
        int from = start;
        while (from < end) {
            int line = text.indexOf('\n', from);
            int to = line < 0 || line > end ? end : line;
            mark(text, from, to, opens, closes, mark);
            from = to + 1;
        }
    }

    /** The marks must touch the text, so the spaces at the ends stay out. */
    private static void mark(String text, int start, int end, String[] opens, String[] closes, String mark) {
        while (start < end && Character.isWhitespace(text.charAt(start))) {
            start++;
        }
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        if (start < end) {
            opens[start] = (opens[start] == null ? "" : opens[start]) + mark;
            closes[end] = mark + (closes[end] == null ? "" : closes[end]);
        }
    }
}
