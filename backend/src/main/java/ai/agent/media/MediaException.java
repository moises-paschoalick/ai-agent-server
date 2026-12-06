package ai.agent.media;

import lombok.Getter;

/** Why a file could not be read (or an answer spoken), in words that can be shown. */
@Getter
public class MediaException extends RuntimeException {

    /** Code of {@link ai.agent.engine.LlmFailures} when a model call failed; null when the problem is the file or the settings. */
    private final String modelFailure;

    public MediaException(String message) {
        this(message, null);
    }

    public MediaException(String message, String modelFailure) {
        super(message, null, false, false);
        this.modelFailure = modelFailure;
    }
}
