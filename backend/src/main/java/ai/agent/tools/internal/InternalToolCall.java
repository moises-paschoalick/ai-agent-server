package ai.agent.tools.internal;

/**
 * One call of an internal tool: the thread, the JSON object the model produced, and how many images
 * internal tools already generated since the last user message (for per-message limits).
 */
public record InternalToolCall(String threadId, String argumentsJson, int priorImagesThisMessage) {
}
