package ai.agent.llm.provider;

import dev.langchain4j.model.TokenCountEstimator;
import dev.langchain4j.model.openai.OpenAiEmbeddingModelName;
import dev.langchain4j.model.openai.OpenAiTokenCountEstimator;

/** Counts the tokens of a text as OpenAI's embedding models do, on this machine. */
public final class OpenAiTokens {

    public static final TokenCountEstimator EMBEDDING = new OpenAiTokenCountEstimator(OpenAiEmbeddingModelName.TEXT_EMBEDDING_3_SMALL);

    private OpenAiTokens() {}
}
