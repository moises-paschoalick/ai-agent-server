package ai.agent.channels;

import java.util.ArrayList;
import java.util.List;

/** Splits a text in pieces a channel can send. The same text always gives the same pieces. */
final class TextParts {

    /** {@code end} exclusive. */
    record Range(int start, int end) {}

    private TextParts() {
    }

    /** Pieces of at most {@code max} characters, preferably ending in a line break or a space; never inside a surrogate pair. */
    static List<String> of(String text, int max) {
        return ranges(text, max).stream().map(r -> text.substring(r.start(), r.end())).toList();
    }

    static List<Range> ranges(String text, int max) {
        List<Range> parts = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + max, text.length());
            if (end < text.length()) {
                end = cut(text, start, end);
            }
            if (!text.substring(start, end).isBlank()) {
                parts.add(new Range(start, end));
            }
            start = end;
        }
        return parts;
    }

    private static int cut(String text, int start, int end) {
        int middle = start + (end - start) / 2;
        for (char separator : new char[]{'\n', ' '}) {
            int at = text.lastIndexOf(separator, end - 1);
            if (at >= middle) {
                return at + 1;
            }
        }
        return Character.isHighSurrogate(text.charAt(end - 1)) ? end - 1 : end;
    }
}
