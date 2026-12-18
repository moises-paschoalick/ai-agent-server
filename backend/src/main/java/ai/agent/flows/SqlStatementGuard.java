package ai.agent.flows;

import ai.agent.errors.ValidationException;

import java.util.Locale;
import java.util.Set;

/**
 * The table viewer's SQL editor takes one read statement. The driver splits a text at each {@code ;} into several
 * statements, and a {@code COMMIT} among them would end the read-only transaction, so this check is a real barrier:
 * it skips strings ({@code '...'}, {@code E'...'}), quoted names, dollar quotes and comments, refuses a {@code ;}
 * followed by anything, and accepts only a statement that starts with a read keyword.
 */
final class SqlStatementGuard {

    static final Set<String> READ = Set.of("SELECT", "WITH", "TABLE", "VALUES", "EXPLAIN", "SHOW");

    private SqlStatementGuard() {
    }

    /** Refuses with 400 what is not one read statement. */
    static void check(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new ValidationException("sql is required: one SELECT, WITH, TABLE, VALUES, EXPLAIN or SHOW statement.");
        }
        String first = null;
        boolean afterSemicolon = false;
        int i = 0;
        int n = sql.length();
        while (i < n) {
            char ch = sql.charAt(i);
            int next = skip(sql, i);
            if (next > i) { // a comment or a quoted part
                boolean comment = ch == '-' || ch == '/';
                if (!comment) {
                    if (afterSemicolon) {
                        throw oneStatement();
                    }
                    if (first == null) {
                        first = "";
                    }
                }
                i = next;
                continue;
            }
            if (Character.isWhitespace(ch)) {
                i++;
                continue;
            }
            if (afterSemicolon) {
                throw oneStatement();
            }
            if (ch == ';') {
                afterSemicolon = true;
                i++;
                continue;
            }
            if (first == null && ch != '(') {
                int end = i;
                while (end < n && Character.isLetter(sql.charAt(end))) {
                    end++;
                }
                first = sql.substring(i, end);
                i = Math.max(end, i + 1);
                continue;
            }
            i++;
        }
        if (first == null || !READ.contains(first.toUpperCase(Locale.ROOT))) {
            throw new ValidationException("Only read statements are accepted: SELECT, WITH, TABLE, VALUES, EXPLAIN or SHOW. "
                    + "The table viewer does not change data.");
        }
    }

    private static ValidationException oneStatement() {
        return new ValidationException("Only one statement is accepted; remove what comes after the ';'.");
    }

    /** The index after the comment or quoted part that starts at {@code i}, or {@code i} when none starts there. */
    private static int skip(String sql, int i) {
        int n = sql.length();
        char ch = sql.charAt(i);
        char next = i + 1 < n ? sql.charAt(i + 1) : 0;
        if (ch == '-' && next == '-') {
            int end = sql.indexOf('\n', i);
            return end < 0 ? n : end + 1;
        }
        if (ch == '/' && next == '*') {
            int depth = 0;
            int j = i;
            while (j < n) {
                if (sql.startsWith("/*", j)) {
                    depth++;
                    j += 2;
                } else if (sql.startsWith("*/", j)) {
                    depth--;
                    j += 2;
                    if (depth == 0) {
                        return j;
                    }
                } else {
                    j++;
                }
            }
            return n;
        }
        if (ch == '\'') {
            boolean escapes = i > 0 && (sql.charAt(i - 1) == 'E' || sql.charAt(i - 1) == 'e')
                    && (i < 2 || !isIdentifierPart(sql.charAt(i - 2)));
            return endOfQuoted(sql, i, '\'', escapes);
        }
        if (ch == '"') {
            return endOfQuoted(sql, i, '"', false);
        }
        if (ch == '$' && (i == 0 || !isIdentifierPart(sql.charAt(i - 1)))) {
            int j = i + 1;
            while (j < n && (Character.isLetterOrDigit(sql.charAt(j)) || sql.charAt(j) == '_')) {
                j++;
            }
            if (j < n && sql.charAt(j) == '$' && (j == i + 1 || !Character.isDigit(sql.charAt(i + 1)))) {
                String tag = sql.substring(i, j + 1);
                int end = sql.indexOf(tag, j + 1);
                return end < 0 ? n : end + tag.length();
            }
        }
        return i;
    }

    private static int endOfQuoted(String sql, int start, char quote, boolean backslashEscapes) {
        int n = sql.length();
        int j = start + 1;
        while (j < n) {
            char c = sql.charAt(j);
            if (backslashEscapes && c == '\\') {
                j += 2;
                continue;
            }
            if (c == quote) {
                if (j + 1 < n && sql.charAt(j + 1) == quote) {
                    j += 2;
                    continue;
                }
                return j + 1;
            }
            j++;
        }
        return n;
    }

    private static boolean isIdentifierPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }
}
