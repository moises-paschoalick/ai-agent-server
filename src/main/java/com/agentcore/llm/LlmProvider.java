package com.agentcore.llm;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;

/**
 * One active provider. Vendor classes stay behind this interface (llm.provider package).
 */
public interface LlmProvider {

    String id();

    String type();

    ChatModel chatModel(String modelName);

    ChatRequestParameters parameters(CallOptions options);
}
