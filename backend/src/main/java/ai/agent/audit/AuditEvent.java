package ai.agent.audit;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * One audit event. Never carries message text, tool arguments or results, instructions or keys:
 * only ids, the hash of the caller's API key, timings, token counts and outcomes.
 * {@code latencyMs} is the model call for {@code llm_call} and the execution of a system tool for
 * {@code tool_call}; {@code ttftMs}, of an {@code llm_call}, the time to its first streamed piece
 * (the latency when it did not stream). {@code id} is null until stored.
 */
public record AuditEvent(
        Long id,
        Instant at,
        String type,
        @JsonProperty("thread_id") String threadId,
        @JsonProperty("run_id") String runId,
        @JsonProperty("assistant_id") String assistantId,
        @JsonProperty("api_key_hash") String apiKeyHash,
        String model,
        @JsonProperty("latency_ms") Long latencyMs,
        @JsonProperty("ttft_ms") Long ttftMs,
        @JsonProperty("prompt_tokens") Integer promptTokens,
        @JsonProperty("completion_tokens") Integer completionTokens,
        @JsonProperty("total_tokens") Integer totalTokens,
        @JsonProperty("tool_name") String toolName,
        String outcome,
        @JsonProperty("error_code") String errorCode,
        Map<String, Object> detail,
        @JsonProperty("cost_usd") BigDecimal costUsd,
        @JsonProperty("input_cost_usd") BigDecimal inputCostUsd,
        @JsonProperty("output_cost_usd") BigDecimal outputCostUsd) {

    public static final String LLM_CALL = "llm_call";
    /** A transcription, image reading or speech of a channel; {@code detail} says which. */
    public static final String MEDIA_CALL = "media_call";
    /** Texts turned into vectors for the knowledge bases; {@code detail.operation}: index, search or check. */
    public static final String EMBEDDING_CALL = "embedding_call";
    /** The captions of a video asked to Apify; its cost is not of a model, so it stays out of the costs. */
    public static final String TRANSCRIPT_CALL = "transcript_call";
    public static final String TOOL_CALL = "tool_call";
    /** Outcome of a {@link #TOOL_CALL} made to an MCP server; {@code detail}: server_id and server_label. */
    public static final String MCP = "mcp";
    /** A read of data by the table viewer: never the rows, the filter values or the SQL. */
    public static final String DB_QUERY = "db_query";
    public static final String RUN_STATUS = "run_status";
    public static final String THREAD_DELETED = "thread_deleted";
    /** A program's call to a conversation route ({@code detail}: method, route, status; count, last_at, run_status). */
    public static final String API_CALL = "api_call";

    /** Without cost (events other than {@code llm_call}, and those stored before costs existed). */
    public AuditEvent(Long id, Instant at, String type, String threadId, String runId, String assistantId,
                      String apiKeyHash, String model, Long latencyMs, Long ttftMs, Integer promptTokens,
                      Integer completionTokens, Integer totalTokens, String toolName, String outcome,
                      String errorCode, Map<String, Object> detail) {
        this(id, at, type, threadId, runId, assistantId, apiKeyHash, model, latencyMs, ttftMs, promptTokens,
                completionTokens, totalTokens, toolName, outcome, errorCode, detail, null, null, null);
    }

    public AuditEvent {
        detail = detail == null ? Map.of() : Map.copyOf(detail);
    }

    /** An event of {@code type} now, by the current caller; the other fields come from the with* copies. */
    public static AuditEvent of(String type) {
        return new AuditEvent(null, Instant.now(), type, null, null, null, AuditContext.caller(),
                null, null, null, null, null, null, null, null, null, Map.of(), null, null, null);
    }

    public AuditEvent withId(Long value) {
        return new AuditEvent(value, at, type, threadId, runId, assistantId, apiKeyHash, model, latencyMs, ttftMs,
                promptTokens, completionTokens, totalTokens, toolName, outcome, errorCode, detail,
                costUsd, inputCostUsd, outputCostUsd);
    }

    public AuditEvent withAt(Instant value) {
        return new AuditEvent(id, value, type, threadId, runId, assistantId, apiKeyHash, model, latencyMs, ttftMs,
                promptTokens, completionTokens, totalTokens, toolName, outcome, errorCode, detail,
                costUsd, inputCostUsd, outputCostUsd);
    }

    public AuditEvent withScope(String thread, String run, String assistant) {
        return new AuditEvent(id, at, type, thread, run, assistant, apiKeyHash, model, latencyMs, ttftMs,
                promptTokens, completionTokens, totalTokens, toolName, outcome, errorCode, detail,
                costUsd, inputCostUsd, outputCostUsd);
    }

    public AuditEvent withCall(String modelName, Long latency, Integer prompt, Integer completion, Integer total) {
        return new AuditEvent(id, at, type, threadId, runId, assistantId, apiKeyHash, modelName, latency, ttftMs,
                prompt, completion, total, toolName, outcome, errorCode, detail,
                costUsd, inputCostUsd, outputCostUsd);
    }

    public AuditEvent withTtft(Long value) {
        return new AuditEvent(id, at, type, threadId, runId, assistantId, apiKeyHash, model, latencyMs, value,
                promptTokens, completionTokens, totalTokens, toolName, outcome, errorCode, detail,
                costUsd, inputCostUsd, outputCostUsd);
    }

    public AuditEvent withTool(String name, Long latency) {
        return new AuditEvent(id, at, type, threadId, runId, assistantId, apiKeyHash, model, latency, ttftMs,
                promptTokens, completionTokens, totalTokens, name, outcome, errorCode, detail,
                costUsd, inputCostUsd, outputCostUsd);
    }

    public AuditEvent withOutcome(String value, String error) {
        return new AuditEvent(id, at, type, threadId, runId, assistantId, apiKeyHash, model, latencyMs, ttftMs,
                promptTokens, completionTokens, totalTokens, toolName, value, error, detail,
                costUsd, inputCostUsd, outputCostUsd);
    }

    public AuditEvent withDetail(Map<String, Object> value) {
        return new AuditEvent(id, at, type, threadId, runId, assistantId, apiKeyHash, model, latencyMs, ttftMs,
                promptTokens, completionTokens, totalTokens, toolName, outcome, errorCode, value,
                costUsd, inputCostUsd, outputCostUsd);
    }

    /** Cost of the call in US$, input and output apart; all null when unknown. */
    public AuditEvent withCost(BigDecimal total, BigDecimal input, BigDecimal output) {
        return new AuditEvent(id, at, type, threadId, runId, assistantId, apiKeyHash, model, latencyMs, ttftMs,
                promptTokens, completionTokens, totalTokens, toolName, outcome, errorCode, detail, total, input, output);
    }
}
