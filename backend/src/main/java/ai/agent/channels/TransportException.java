package ai.agent.channels;

/**
 * A failed call to the service behind a channel, with a message that can be shown to the operator.
 * {@code code} is the error code of the service, or 0 when there was no valid answer. {@code retryAfter} is how
 * many seconds the service asked to wait, or null. {@code permanent}: repeating the call would not help, or
 * could deliver the message twice.
 */
class TransportException extends RuntimeException {

    private final int code;
    private final Integer retryAfter;
    private final boolean permanent;

    TransportException(int code, Integer retryAfter, boolean permanent, String message) {
        super(message);
        this.code = code;
        this.retryAfter = retryAfter;
        this.permanent = permanent;
    }

    int code() {
        return code;
    }

    Integer retryAfter() {
        return retryAfter;
    }

    boolean permanent() {
        return permanent;
    }
}
