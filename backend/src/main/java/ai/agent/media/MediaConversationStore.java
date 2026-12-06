package ai.agent.media;

import ai.agent.memory.ConversationStore;
import ai.agent.memory.MessageImage;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Keeps the images of messages in the {@link MediaStore}: an appended message with inline images is
 * stored with references instead, in the same order, and deleting a thread deletes its media.
 * Every write path (POST /chat, /v1 messages, threads and runs) goes through {@link #append}, so they
 * all store images the same way; everything else passes through.
 */
public class MediaConversationStore implements ConversationStore {

    private final ConversationStore delegate;
    private final MediaStore media;

    public MediaConversationStore(ConversationStore delegate, MediaStore media) {
        this.delegate = delegate;
        this.media = media;
    }

    @Override
    public void append(String threadId, StoredMessage message) {
        delegate.append(threadId, withStoredImages(threadId, message));
    }

    @Override
    public void delete(String threadId) {
        delegate.delete(threadId);
        media.deleteThread(threadId);
    }

    private StoredMessage withStoredImages(String threadId, StoredMessage m) {
        if (m.images().stream().allMatch(MessageImage::inMediaStore)) {
            return m;
        }
        delegate.thread(threadId); // 404 before writing media for a thread that does not exist
        List<MessageImage> images = new ArrayList<>();
        for (MessageImage image : m.images()) {
            images.add(image.inMediaStore() ? image : MessageImage.stored(image.mimeType(),
                    media.save(threadId, MediaKind.IMAGE, image.mimeType(), Base64.getDecoder().decode(image.data())).id()));
        }
        return new StoredMessage(m.id(), m.threadId(), m.role(), m.content(), m.toolCalls(), m.toolCallId(), m.toolName(),
                m.turnId(), m.runId(), m.assistantId(), m.createdAt(), m.metadata(), List.copyOf(images), m.files());
    }

    @Override
    public String create(Map<String, String> metadata) {
        return delegate.create(metadata);
    }

    @Override
    public ThreadInfo thread(String threadId) {
        return delegate.thread(threadId);
    }

    @Override
    public ThreadInfo setMetadata(String threadId, Map<String, String> metadata) {
        return delegate.setMetadata(threadId, metadata);
    }

    @Override
    public boolean exists(String threadId) {
        return delegate.exists(threadId);
    }

    @Override
    public List<String> ids() {
        return delegate.ids();
    }

    @Override
    public List<ThreadSummary> summaries() {
        return delegate.summaries();
    }

    @Override
    public List<StoredMessage> messages(String threadId) {
        return delegate.messages(threadId);
    }


    @Override
    public List<ToolCall> pendingToolCalls(String threadId) {
        return delegate.pendingToolCalls(threadId);
    }

    @Override
    public void closePendingToolCalls(String threadId, String result) {
        delegate.closePendingToolCalls(threadId, result);
    }

    @Override
    public String toolCallAssistant(String threadId) {
        return delegate.toolCallAssistant(threadId);
    }

    @Override
    public void appendToolResult(String threadId, ToolCall call, String result) {
        delegate.appendToolResult(threadId, call, result);
    }

    @Override
    public int toolRoundsSinceLastUserMessage(String threadId) {
        return delegate.toolRoundsSinceLastUserMessage(threadId);
    }
}
