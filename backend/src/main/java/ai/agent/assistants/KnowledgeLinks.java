package ai.agent.assistants;

import java.util.List;

/** Whether an assistant can use some knowledge bases. */
@FunctionalInterface
public interface KnowledgeLinks {

    /** Where the ids come from, named in the errors. */
    String PARAM = "tool_resources.file_search.vector_store_ids";

    /** 400 when a base does not exist or they cannot be used together; {@code current}: the ones already linked. */
    void check(List<String> ids, List<String> current);

    static KnowledgeLinks unchecked() {
        return (ids, current) -> {};
    }
}
