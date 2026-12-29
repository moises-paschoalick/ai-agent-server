package ai.agent.knowledge;

import java.util.Map;

/** A set of documents, also a vector store of /v1. The model and its number of dimensions never change. */
public record KnowledgeBase(String id, String name, String description, String embeddingModel, int dimensions,
                            Map<String, String> metadata, long createdAt) {

    public KnowledgeBase {
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }
}
