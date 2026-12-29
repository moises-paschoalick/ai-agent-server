package ai.agent.knowledge;

import ai.agent.errors.ApiException;
import org.springframework.http.HttpStatus;

/** Whether the knowledge bases can be used; {@code reason} says what is missing, null when nothing is. */
public record KnowledgeAvailability(String reason) {

    public static final String CODE = "knowledge_unavailable";

    public static KnowledgeAvailability ready() {
        return new KnowledgeAvailability(null);
    }

    public static KnowledgeAvailability memoryStore() {
        return new KnowledgeAvailability("Knowledge bases need PostgreSQL with pgvector: set AGENT_STORE=postgres and DATABASE_URL.");
    }

    public boolean available() {
        return reason == null;
    }

    /** 400 with the reason when the bases cannot be used. */
    public void require() {
        if (!available()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request_error", CODE, reason);
        }
    }
}
