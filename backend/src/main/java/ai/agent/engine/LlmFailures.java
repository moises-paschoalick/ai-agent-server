package ai.agent.engine;

import ai.agent.errors.ApiException;
import ai.agent.errors.LlmRateLimitException;
import ai.agent.errors.LlmTimeoutException;
import ai.agent.errors.LlmUpstreamException;
import ai.agent.security.SecretMasker;
import dev.langchain4j.exception.RateLimitException;
import dev.langchain4j.exception.TimeoutException;
import dev.langchain4j.model.output.TokenUsage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;

/**
 * Typed failure codes for model calls. Messages are fixed: the provider's own message
 * may carry details (or a key) and is never passed on. The log gets it, with the keys masked.
 */
@Slf4j
public final class LlmFailures {

    public static final String RATE_LIMIT = "rate_limit_exceeded";
    public static final String TIMEOUT = "timeout";
    public static final String SERVER_ERROR = "server_error";
    public static final String TOOLS_NOT_SUPPORTED = "tools_not_supported";
    public static final String TOOLS_NOT_SUPPORTED_MESSAGE =
            "This model does not support tools. Remove the assistant's tools or choose another model.";

    private LlmFailures() {
    }

    public static RunOutcome.FailedOutcome classify(RuntimeException e, TokenUsage usage) {
        return classify(e, usage, null);
    }

    /** As {@link #classify(RuntimeException, TokenUsage)}, naming the model in the log. */
    public static RunOutcome.FailedOutcome classify(RuntimeException e, TokenUsage usage, String model) {
        log.warn("Language model call failed: {}{}: {}", model == null ? "" : model + " ",
                e.getClass().getSimpleName(), SecretMasker.mask(e.getMessage()));
        if (e instanceof RateLimitException) {
            return new RunOutcome.FailedOutcome(RATE_LIMIT, "The language model rate limit was exceeded.", usage);
        }
        if (e instanceof TimeoutException) {
            return new RunOutcome.FailedOutcome(TIMEOUT, "The language model call timed out.", usage);
        }
        return new RunOutcome.FailedOutcome(SERVER_ERROR, "The language model call failed.", usage);
    }

    /** The model takes no tools and the run declares some. */
    public static RunOutcome.FailedOutcome toolsNotSupported(TokenUsage usage) {
        return new RunOutcome.FailedOutcome(TOOLS_NOT_SUPPORTED, TOOLS_NOT_SUPPORTED_MESSAGE, usage);
    }

    /** HTTP error for a failed outcome in the sync contract. */
    public static ApiException toApiException(RunOutcome.FailedOutcome failed) {
        return switch (failed.code()) {
            case RATE_LIMIT -> new LlmRateLimitException(failed.message());
            case TIMEOUT -> new LlmTimeoutException(failed.message());
            case TOOLS_NOT_SUPPORTED -> new ApiException(HttpStatus.BAD_REQUEST, "invalid_request_error",
                    TOOLS_NOT_SUPPORTED, failed.message());
            default -> new LlmUpstreamException(failed.message());
        };
    }
}
