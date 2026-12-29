package ai.agent.knowledge;

/**
 * An uploaded file, without its bytes. {@code origin}: who sent it, which says when it is deleted. {@code video}: the
 * YouTube video whose captions are the file, or null.
 */
public record KnowledgeFile(String id, String name, String mimeType, int size, String origin, long createdAt, YoutubeVideo video) {

    /** Sent to a base by /knowledge-bases: deleted with the last base that uses it. */
    public static final String PANEL = "panel";
    /** Sent by /v1/files: kept until DELETE /v1/files/{id}. */
    public static final String V1 = "v1";

    public KnowledgeFile(String id, String name, String mimeType, int size, String origin, long createdAt) {
        this(id, name, mimeType, size, origin, createdAt, null);
    }

    /** A video whose captions did not come yet: every other file has content. */
    public boolean waitsForText() {
        return video != null && size == 0;
    }
}
