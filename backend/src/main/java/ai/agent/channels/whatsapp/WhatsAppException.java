package ai.agent.channels.whatsapp;

/**
 * A failed Graph API call. {@code code} is Meta's error code or, without one, the HTTP status; 0 when there was no
 * valid answer: the call may or may not have had effect. {@code retryAfter} is how many seconds Meta asked to wait, or null.
 */
public class WhatsAppException extends RuntimeException {

    private final int code;
    private final int status;
    private final Integer retryAfter;

    WhatsAppException(int code, int status, Integer retryAfter, String message) {
        super(message);
        this.code = code;
        this.status = status;
        this.retryAfter = retryAfter;
    }

    public int code() {
        return code;
    }

    public Integer retryAfter() {
        return retryAfter;
    }

    /** The access token is wrong, expired, or has no permission. */
    public boolean invalidToken() {
        return code == 190 || status == 401 || code == 10 || (code >= 200 && code < 300);
    }

    /** The id in the call does not exist, or the token cannot see it. */
    public boolean unknownObject() {
        return code == 100 || status == 404;
    }

    /** Too many calls (of the app, of the number or to the same contact) or a failure on Meta's side. */
    public boolean temporary() {
        return status == 429 || status >= 500 || code == 4 || code == 80007 || code == 130429 || code == 131056;
    }
}
