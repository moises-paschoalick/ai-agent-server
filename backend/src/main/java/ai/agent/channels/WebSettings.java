package ai.agent.channels;

import java.util.List;

/**
 * What the web chat shows. {@code starterPrompts}: buttons shown before the first message; {@code quickReplies}: the
 * assistant may end an answer with a menu of options (see {@link WebReply}). Null in Telegram channels and in old ones.
 */
public record WebSettings(String welcomeText, List<String> starterPrompts, Boolean quickReplies) {

    public static final int MAX_STARTER_PROMPTS = 6;
    public static final int MAX_STARTER_PROMPT = 120;
    public static final int MAX_WELCOME = 1000;
    public static final WebSettings EMPTY = new WebSettings(null, List.of(), false);

    public WebSettings {
        starterPrompts = starterPrompts == null ? List.of() : List.copyOf(starterPrompts);
        quickReplies = quickReplies != null && quickReplies;
    }
}
