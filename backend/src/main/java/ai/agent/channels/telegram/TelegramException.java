package ai.agent.channels.telegram;

/**
 * A failed Bot API call. Never carries the URL (the token is part of it) nor the original exception.
 * {@code code} is Telegram's error code, or 0 when there was no valid answer: the call may or may not
 * have had effect. {@code retryAfter} is how many seconds Telegram asked to wait, or null.
 */
public class TelegramException extends RuntimeException {

    private final int code;
    private final Integer retryAfter;

    TelegramException(int code, String description, Integer retryAfter) {
        super(description);
        this.code = code;
        this.retryAfter = retryAfter;
    }

    public int code() {
        return code;
    }

    public Integer retryAfter() {
        return retryAfter;
    }

    /** The token is wrong or was revoked (Telegram answers 404 to a token it does not recognize). */
    public boolean invalidToken() {
        return code == 401 || code == 404;
    }
}
