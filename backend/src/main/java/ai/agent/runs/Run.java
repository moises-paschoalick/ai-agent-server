package ai.agent.runs;

import ai.agent.assistants.AssistantTool;
import ai.agent.assistants.FileSearch;
import ai.agent.assistants.McpItem;
import ai.agent.memory.ToolCall;
import lombok.With;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * Immutable snapshot of a run; every transition stores a new copy (under the thread lock), so
 * readers never see an intermediate state. Model, instructions, tools and sampling are frozen
 * at creation (with the search in the knowledge bases and the MCP servers), and so are its origin, entry, the hash of the caller's key and the user message it answers.
 */
@With
public record Run(
        String id,
        String threadId,
        String assistantId,
        long createdAt,
        RunStatus status,
        List<ToolCall> requiredToolCalls,
        LastError lastError,
        Long expiresAt,
        Long startedAt,
        Long cancelledAt,
        Long failedAt,
        Long completedAt,
        String incompleteReason,
        String model,
        String instructions,
        List<AssistantTool> tools,
        Map<String, String> metadata,
        RunUsage usage,
        Double temperature,
        Double topP,
        JsonNode toolChoice,
        Boolean parallelToolCalls,
        String origin,
        String entry,
        String caller,
        String userMessageId,
        FileSearch fileSearch,
        List<McpItem> mcp) {

    /** Where the run came from, decided by the server (never by the client's metadata); null on runs stored before. */
    public static final String ORIGIN_PLAYGROUND = "playground";
    public static final String ORIGIN_API = "api";
    public static final String ORIGIN_CHANNEL = "channel";
    /** Which route created it: POST /chat, or the /v1 runs (a channel's run goes through them too). */
    public static final String ENTRY_CHAT = "chat";
    public static final String ENTRY_V1 = "v1";

    public record LastError(String code, String message) {}

    /** A run without origin, entry, caller and user message (tests, runs stored before they existed). */
    public Run(String id, String threadId, String assistantId, long createdAt, RunStatus status,
               List<ToolCall> requiredToolCalls, LastError lastError, Long expiresAt, Long startedAt, Long cancelledAt,
               Long failedAt, Long completedAt, String incompleteReason, String model, String instructions,
               List<AssistantTool> tools, Map<String, String> metadata, RunUsage usage, Double temperature, Double topP,
               JsonNode toolChoice, Boolean parallelToolCalls) {
        this(id, threadId, assistantId, createdAt, status, requiredToolCalls, lastError, expiresAt, startedAt, cancelledAt,
                failedAt, completedAt, incompleteReason, model, instructions, tools, metadata, usage, temperature, topP,
                toolChoice, parallelToolCalls, null, null, null, null, null, null);
    }

    public Run {
        requiredToolCalls = requiredToolCalls == null ? List.of() : List.copyOf(requiredToolCalls);
        tools = tools == null ? List.of() : List.copyOf(tools);
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
        usage = usage == null ? RunUsage.ZERO : usage;
        fileSearch = fileSearch == null ? FileSearch.none() : fileSearch;
        mcp = mcp == null ? List.of() : List.copyOf(mcp);
    }
}
