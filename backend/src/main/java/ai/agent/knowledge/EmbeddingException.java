package ai.agent.knowledge;

import lombok.Getter;

/** An embedding call that failed: a code (rate_limit_exceeded, timeout or server_error) and a message safe to show. */
@Getter
public class EmbeddingException extends RuntimeException {

    private final String code;

    public EmbeddingException(String code, String message) {
        super(message);
        this.code = code;
    }
}
