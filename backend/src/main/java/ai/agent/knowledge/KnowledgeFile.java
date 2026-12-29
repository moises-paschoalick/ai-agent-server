package ai.agent.knowledge;

/** An uploaded file, without its bytes. {@code origin}: who sent it, which says when it is deleted. */
public record KnowledgeFile(String id, String name, String mimeType, int size, String origin, long createdAt) {

    /** Sent to a base by /knowledge-bases: deleted with the last base that uses it. */
    public static final String PANEL = "panel";
    /** Sent by /v1/files: kept until DELETE /v1/files/{id}. */
    public static final String V1 = "v1";
}
