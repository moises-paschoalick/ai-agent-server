package ai.agent.security;

import java.util.Comparator;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.regex.Pattern;

/**
 * Makes a provider's error message safe to log: every registered API key becomes {@code ***}, as
 * does any value after {@code key=} or {@code Bearer } (keys the server does not know, such as a
 * proxy's), and the text is cut at {@link #MAX_LENGTH} characters. The provider registry registers
 * the keys of the active providers at startup.
 */
public final class SecretMasker {

    public static final int MAX_LENGTH = 500;
    static final String MASK = "***";

    /** Shorter values are not treated as keys, so a stray short value never masks common words. */
    private static final int MIN_KEY_LENGTH = 8;
    private static final Pattern KEY_VALUE = Pattern.compile("(?i)(key=|bearer\\s+)[^\\s&\"',;]+");
    private static final Set<String> KEYS = new CopyOnWriteArraySet<>();

    private SecretMasker() {
    }

    public static void register(String key) {
        if (key != null && key.strip().length() >= MIN_KEY_LENGTH) {
            KEYS.add(key.strip());
        }
    }

    /** For tests. */
    static void clear() {
        KEYS.clear();
    }

    public static String mask(String text) {
        if (text == null) {
            return "";
        }
        String masked = text;
        // Longest first: a key that is part of another must not leave the rest of the other visible
        for (String key : KEYS.stream().sorted(Comparator.comparingInt(String::length).reversed()).toList()) {
            masked = masked.replace(key, MASK);
        }
        masked = KEY_VALUE.matcher(masked).replaceAll("$1" + MASK);
        return masked.length() <= MAX_LENGTH ? masked : masked.substring(0, MAX_LENGTH) + "...";
    }
}
