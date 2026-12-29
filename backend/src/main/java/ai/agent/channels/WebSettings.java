package ai.agent.channels;

import java.util.List;

/**
 * What the web chat shows and who may use it. {@code starterPrompts}: buttons shown before the first message;
 * {@code quickReplies}: the assistant may end an answer with a menu of options (see {@link WebReply}).
 * {@code allowedOrigins}: sites that may use the chat ({@code https://site.com}, {@code https://*.site.com});
 * empty = only the chat page of this server.
 * {@code blockBots}: requests without a browser User-Agent are refused. The limits are null to use the server's defaults
 * ({@code agent.web-chat.*}). All null in Telegram channels and in channels saved before they existed.
 */
public record WebSettings(String welcomeText, List<String> starterPrompts, Boolean quickReplies,
                          List<String> allowedOrigins, Boolean blockBots,
                          Integer messagesPerMinutePerIp, Integer messagesPerHourPerVisitor, Integer messagesPerDay) {

    public static final int MAX_STARTER_PROMPTS = 6;
    public static final int MAX_STARTER_PROMPT = 120;
    public static final int MAX_WELCOME = 1000;
    public static final int MAX_ORIGINS = 20;
    public static final WebSettings EMPTY = new WebSettings(null, List.of(), false, List.of(), false, null, null, null);

    public WebSettings {
        starterPrompts = starterPrompts == null ? List.of() : List.copyOf(starterPrompts);
        quickReplies = quickReplies != null && quickReplies;
        allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        blockBots = blockBots != null && blockBots;
    }

}
