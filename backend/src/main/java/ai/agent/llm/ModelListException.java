package ai.agent.llm;

/**
 * A provider's model list could not be read. The message carries only the provider-independent
 * reason (HTTP status or error type), never the request, the response body or the api-key.
 */
public class ModelListException extends RuntimeException {

    public ModelListException(String message) {
        super(message);
    }
}
