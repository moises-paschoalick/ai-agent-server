package ai.agent.memory;

import ai.agent.common.Ids;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * One message of a conversation, in the application's own model. Converted to LangChain4j
 * messages on every model call, so ids and visibility stay under our control.
 */
public record StoredMessage(
        String id,
        String threadId,
        Role role,
        String content,
        List<ToolCall> toolCalls,
        String toolCallId,
        String toolName,
        String turnId,
        String runId,
        String assistantId,
        long createdAt,
        Map<String, String> metadata,
        List<MessageImage> images,
        List<MessageFile> files,
        String incompleteReason) {

    /** {@link #incompleteReason} of an answer stopped before its end: shown, but never sent back to the model. */
    public static final String RUN_CANCELLED = "run_cancelled";
    /** {@link #incompleteReason} of an answer cut by the token limit. */
    public static final String MAX_TOKENS = "max_completion_tokens";

    public enum Role { USER, ASSISTANT, TOOL }

    public StoredMessage {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
        images = images == null ? List.of() : List.copyOf(images);
        files = files == null ? List.of() : List.copyOf(files);
    }

    /** Shown to clients: user messages and assistant text without tool calls. */
    public boolean visible() {
        return switch (role) {
            case USER -> true;
            case ASSISTANT -> toolCalls.isEmpty() && content != null && !content.isEmpty();
            case TOOL -> false;
        };
    }

    /** The content followed by the text of each file: what the assistant and /v1 clients get. */
    public String fullText() {
        String text = content;
        for (MessageFile file : files) {
            text = MessageFile.append(text, file.name(), file.text());
        }
        return text;
    }

    public static StoredMessage user(String threadId, String content) {
        return user(threadId, content, List.of());
    }

    /** User message with images (already validated); {@code content} may be empty. */
    public static StoredMessage user(String threadId, String content, List<MessageImage> images) {
        return user(threadId, content, images, List.of());
    }

    public static StoredMessage user(String threadId, String content, List<MessageImage> images, List<MessageFile> files) {
        return new StoredMessage(newId(), threadId, Role.USER, content == null ? "" : content, List.of(), null, null,
                null, null, null, now(), Map.of(), images, files, null);
    }

    public static StoredMessage assistantText(String threadId, String content, String runId, String assistantId) {
        return assistantText(threadId, content, runId, assistantId, List.of());
    }

    /** Assistant answer with the images internal tools generated for it. */
    public static StoredMessage assistantText(String threadId, String content, String runId, String assistantId,
                                              List<MessageImage> images) {
        return new StoredMessage(newId(), threadId, Role.ASSISTANT, content, List.of(), null, null, null, runId, assistantId, now(), Map.of(), images, List.of(), null);
    }

    public static StoredMessage assistantToolCalls(String threadId, String content, List<ToolCall> toolCalls,
                                                   String turnId, String runId, String assistantId) {
        return new StoredMessage(newId(), threadId, Role.ASSISTANT, content == null ? "" : content, toolCalls,
                null, null, turnId, runId, assistantId, now(), Map.of(), List.of(), List.of(), null);
    }

    public static StoredMessage toolResult(String threadId, ToolCall call, String result, String turnId, String runId) {
        return toolResult(threadId, call, result, turnId, runId, List.of());
    }

    /** Tool result with the media an internal tool produced (never sent to the model as images). */
    public static StoredMessage toolResult(String threadId, ToolCall call, String result, String turnId, String runId,
                                           List<MessageImage> images) {
        return new StoredMessage(newId(), threadId, Role.TOOL, result, List.of(), call.id(), call.name(),
                turnId, runId, null, now(), Map.of(), images, List.of(), null);
    }

    /** Same message with the given metadata (used by /v1). */
    public StoredMessage withMetadata(Map<String, String> value) {
        return new StoredMessage(id, threadId, role, content, toolCalls, toolCallId, toolName, turnId, runId,
                assistantId, createdAt, value, images, files, incompleteReason);
    }

    /** Same message with other images. */
    public StoredMessage withImages(List<MessageImage> value) {
        return new StoredMessage(id, threadId, role, content, toolCalls, toolCallId, toolName, turnId, runId,
                assistantId, createdAt, metadata, value, files, incompleteReason);
    }

    /** Same answer, marked as ended before its time: {@link #RUN_CANCELLED} or {@link #MAX_TOKENS}. */
    public StoredMessage incomplete(String reason) {
        return new StoredMessage(id, threadId, role, content, toolCalls, toolCallId, toolName, turnId, runId,
                assistantId, createdAt, metadata, images, files, reason);
    }

    /** Stopped by the user or left by the client. */
    public boolean interrupted() {
        return RUN_CANCELLED.equals(incompleteReason);
    }

    private static String newId() {
        return Ids.newId("msg_");
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }
}
