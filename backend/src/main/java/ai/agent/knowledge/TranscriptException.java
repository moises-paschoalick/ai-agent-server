package ai.agent.knowledge;

import lombok.Getter;

/** The transcript of a video did not come. The message is ours, to show: never the answer of the service. */
@Getter
class TranscriptException extends RuntimeException {

    static final String UNAVAILABLE = "transcript_unavailable";
    static final String TOKEN_REFUSED = "apify_token_refused";
    static final String NO_CREDIT = "apify_no_credit";
    static final String GONE = "apify_run_gone";

    private final String code;
    /** The same call may work in a moment. */
    private final boolean passing;

    TranscriptException(String code, String message) {
        this(code, message, false);
    }

    TranscriptException(String code, String message, boolean passing) {
        super(message);
        this.code = code;
        this.passing = passing;
    }
}
