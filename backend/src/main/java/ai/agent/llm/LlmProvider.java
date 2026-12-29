package ai.agent.llm;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.embedding.EmbeddingModel;

import java.time.Duration;

/**
 * One active provider. Vendor classes stay behind this interface (llm.provider package).
 */
public interface LlmProvider {

    String id();

    String type();

    ChatModel chatModel(String modelName);

    /** The same model answering in pieces; same parameters as {@link #chatModel}. */
    default StreamingChatModel streamingChatModel(String modelName) {
        throw new UnsupportedOperationException("Provider type '" + type() + "' does not stream.");
    }

    /** How many times a streamed call that failed before its first piece is repeated ({@link #chatModel} repeats by itself). */
    default int maxRetries() {
        return 0;
    }

    /** How long a streamed call waits for the next piece; null waits for as long as it takes. */
    default Duration timeout() {
        return null;
    }

    /** Turns texts into vectors; null when this provider has no embeddings. */
    default EmbeddingModel embeddingModel(String modelName) {
        return null;
    }

    ChatRequestParameters parameters(CallOptions options);

    /** The parameters of a call to {@code modelName}, for providers whose models need other ones when there are tools. */
    default ChatRequestParameters parameters(CallOptions options, String modelName, boolean withTools) {
        return parameters(options);
    }
}
