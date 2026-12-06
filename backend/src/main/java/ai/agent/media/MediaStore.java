package ai.agent.media;

import java.util.Optional;

/**
 * Media files of the threads (images, audio and PDFs), each written once under a "med_" id and
 * never changed: in memory or in PostgreSQL, following {@code agent.store.type}.
 */
public interface MediaStore {

    MediaItem save(String threadId, MediaKind kind, String mimeType, byte[] bytes);

    Optional<MediaContent> find(String id);

    /** Nothing happens when it does not exist. */
    void delete(String id);

    /** Removes every media file of the thread (nothing happens when it has none). */
    void deleteThread(String threadId);
}
