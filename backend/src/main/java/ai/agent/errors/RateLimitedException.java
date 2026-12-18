package ai.agent.errors;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** 429 of the web chat, with when to try again (the Retry-After header, in seconds). */
@Getter
public class RateLimitedException extends ApiException {

    private final long retryAfterSeconds;

    public RateLimitedException(String message, long retryAfterSeconds) {
        super(HttpStatus.TOO_MANY_REQUESTS, "rate_limit_error", "rate_limit_exceeded", message);
        this.retryAfterSeconds = retryAfterSeconds;
    }
}
