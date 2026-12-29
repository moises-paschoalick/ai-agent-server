package ai.agent.channels;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An answer of a web channel split into its text and the menu of options the assistant may end it with (generative UI):
 * <pre>
 * ```options
 * - First option
 * - Second option
 * ```
 * </pre>
 * Plain text, so it works with any model, with or without tool calling. Only the last block counts; an answer
 * without one has no options.
 */
public record WebReply(String text, List<String> options) {

    public static final int MAX_OPTIONS = 6;
    static final int MAX_OPTION = 120;

    /** Sent as additional instructions of the run when the channel has quick replies on. */
    static final String INSTRUCTIONS = """
            You are answering in a web chat. When the person would benefit from choosing among a few next steps or \
            answers (up to 6), end your message with a block in exactly this format, one short option per line:
            ```options
            - First option
            - Second option
            ```
            The chat shows each line as a button, and a click sends its text as the person's next message. Write the \
            options in the language of the conversation, keep each under 60 characters, and leave the block out when \
            there is nothing to choose. Never mention the block itself.""";

    private static final Pattern BLOCK = Pattern.compile("```\\s*options[^\\n]*\\n(.*?)(?:```|\\z)", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern BULLET = Pattern.compile("^\\s*(?:[-*•]|\\d+[.)])\\s+");

    public WebReply {
        text = text == null ? "" : text;
        options = options == null ? List.of() : List.copyOf(options);
    }

    public static WebReply parse(String answer) {
        if (answer == null || answer.isBlank()) {
            return new WebReply("", List.of());
        }
        Matcher matcher = BLOCK.matcher(answer);
        int start = -1;
        int end = -1;
        String body = null;
        while (matcher.find()) {
            start = matcher.start();
            end = matcher.end();
            body = matcher.group(1);
        }
        if (body == null) {
            return new WebReply(answer.strip(), List.of());
        }
        List<String> options = new ArrayList<>();
        for (String line : body.split("\\R")) {
            String option = BULLET.matcher(line).replaceFirst("").strip();
            if (option.isEmpty() || options.contains(option)) {
                continue;
            }
            options.add(option.length() > MAX_OPTION ? option.substring(0, MAX_OPTION).strip() : option);
            if (options.size() == MAX_OPTIONS) {
                break;
            }
        }
        String text = (answer.substring(0, start) + answer.substring(end)).strip();
        return new WebReply(text, options);
    }
}
