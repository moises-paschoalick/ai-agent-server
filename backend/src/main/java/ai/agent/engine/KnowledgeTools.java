package ai.agent.engine;

import ai.agent.tools.ToolDefinition;

import java.util.Optional;

/** The search in the knowledge bases of the assistant, offered to the model as a tool and run on the server. */
public interface KnowledgeTools {

    String NAME = "search_knowledge";

    record Call(String threadId, String runId, String assistantId) {}

    /** Describes the bases of the selection to the model; empty when there is none to search. */
    Optional<ToolDefinition> definition(KnowledgeSelection selection);

    /** The chunks found, as text; a failure is a text that starts with "Error:". */
    String search(KnowledgeSelection selection, String argumentsJson, Call call);

    static KnowledgeTools none() {
        return new KnowledgeTools() {
            @Override
            public Optional<ToolDefinition> definition(KnowledgeSelection selection) {
                return Optional.empty();
            }

            @Override
            public String search(KnowledgeSelection selection, String argumentsJson, Call call) {
                throw new IllegalStateException("There are no knowledge bases");
            }
        };
    }
}
