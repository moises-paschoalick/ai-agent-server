package ai.agent.engine;

import lombok.extern.slf4j.Slf4j;
import ai.agent.audit.AuditEvent;
import ai.agent.audit.AuditLog;
import ai.agent.common.Ids;
import ai.agent.costs.CallCost;
import ai.agent.costs.ModelPrices;
import ai.agent.errors.ApiException;
import ai.agent.llm.CallOptions;
import ai.agent.llm.LlmGateway;
import ai.agent.llm.LlmResult;
import ai.agent.llm.ModelPricing;
import ai.agent.llm.StreamCancelledException;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
import ai.agent.llm.ToolSupport;
import ai.agent.tools.SchemaConverter;
import ai.agent.tools.ToolDefinition;
import ai.agent.media.MediaItem;
import ai.agent.media.MediaResolver;
import ai.agent.media.MediaStore;
import ai.agent.memory.MessageImage;
import ai.agent.tools.internal.GeneratedMedia;
import ai.agent.tools.internal.InternalToolCall;
import ai.agent.tools.internal.InternalToolExecutor;
import ai.agent.tools.internal.InternalToolResult;
import ai.agent.tools.SystemToolExecutor;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.model.output.TokenUsage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * The agent loop: sends the history and tools to the model, runs system, internal, flow and MCP tools on
 * the server and repeats, and stops on text, on client (dynamic) tool calls, on the round limit or on a
 * typed failure. Everything that happens is recorded in the conversation. Model calls always stream, so a
 * cancelled execution stops the generation at once; what the model had written is recorded as interrupted.
 * A listener in the context gets the text as it is generated. A model
 * that takes no tools gets none of the system and internal tools, and a run with declared tools
 * fails with {@code tools_not_supported}; when the provider refuses tools, the model is remembered
 * and the call is repeated once without them.
 */
@Slf4j
@Component
public class AgentRunner {

    public static final String NOT_EXECUTED = "Tool call not executed.";

    private final ConversationStore conversations;
    private final LlmGateway gateway;
    private final SystemToolExecutor systemTools;
    private final int maxToolRounds;
    private final AuditLog audit;
    private final MediaResolver media;
    private final InternalToolExecutor internalTools;
    private final MediaStore mediaStore;
    private final ToolSupport toolSupport;
    private final ModelPrices prices;
    private final FlowTools flowTools;
    private final KnowledgeTools knowledge;
    private final McpTools mcp;

    @Autowired
    public AgentRunner(ConversationStore conversations, LlmGateway gateway, SystemToolExecutor systemTools,
                       @Value("${agent.engine.max-tool-rounds:10}") int maxToolRounds, AuditLog audit,
                       MediaResolver media, InternalToolExecutor internalTools, MediaStore mediaStore,
                       ToolSupport toolSupport, ModelPrices prices, FlowTools flowTools, KnowledgeTools knowledge, McpTools mcp) {
        this.conversations = conversations;
        this.gateway = gateway;
        this.systemTools = systemTools;
        this.maxToolRounds = maxToolRounds;
        this.audit = audit;
        this.media = media;
        this.internalTools = internalTools;
        this.mediaStore = mediaStore;
        this.toolSupport = toolSupport;
        this.prices = prices;
        this.flowTools = flowTools;
        this.knowledge = knowledge;
        this.mcp = mcp;
    }

    /** Without knowledge bases nor MCP servers (tests). */
    public AgentRunner(ConversationStore conversations, LlmGateway gateway, SystemToolExecutor systemTools,
                       int maxToolRounds, AuditLog audit, MediaResolver media, InternalToolExecutor internalTools,
                       MediaStore mediaStore, ToolSupport toolSupport, ModelPrices prices, FlowTools flowTools) {
        this(conversations, gateway, systemTools, maxToolRounds, audit, media, internalTools, mediaStore, toolSupport, prices,
                flowTools, KnowledgeTools.none(), McpTools.none());
    }

    /** Without flows (tests). */
    public AgentRunner(ConversationStore conversations, LlmGateway gateway, SystemToolExecutor systemTools,
                       int maxToolRounds, AuditLog audit, MediaResolver media, InternalToolExecutor internalTools,
                       MediaStore mediaStore, ToolSupport toolSupport, ModelPrices prices) {
        this(conversations, gateway, systemTools, maxToolRounds, audit, media, internalTools, mediaStore, toolSupport, prices,
                FlowTools.none());
    }

    /** Without prices: every call has an unknown cost (tests). */
    public AgentRunner(ConversationStore conversations, LlmGateway gateway, SystemToolExecutor systemTools,
                       int maxToolRounds, AuditLog audit, MediaResolver media, InternalToolExecutor internalTools,
                       MediaStore mediaStore, ToolSupport toolSupport) {
        this(conversations, gateway, systemTools, maxToolRounds, audit, media, internalTools, mediaStore, toolSupport,
                ModelPrices.none());
    }

    /** Without media nor internal tools (tests). */
    public AgentRunner(ConversationStore conversations, LlmGateway gateway, SystemToolExecutor systemTools,
                       int maxToolRounds, AuditLog audit) {
        this(conversations, gateway, systemTools, maxToolRounds, audit, MediaResolver.inlineOnly(),
                InternalToolExecutor.none(), null, ToolSupport.none());
    }

    /** Without an audit trail (tests). */
    public AgentRunner(ConversationStore conversations, LlmGateway gateway, SystemToolExecutor systemTools, int maxToolRounds) {
        this(conversations, gateway, systemTools, maxToolRounds, AuditLog.discarding());
    }

    public RunOutcome run(String threadId, RunConfig config, RunContext ctx) {
        conversations.messages(threadId);

        // Without its bases or services the assistant would answer from nothing: the model has to take tools, as with declared ones
        Optional<ToolDefinition> search = knowledge.definition(config.knowledge());
        // Only these can be called, whatever name the model writes
        Map<String, McpTools.Tool> mcpTools = mcp.tools(config.mcp()).stream()
                .collect(Collectors.toMap(McpTools.Tool::name, t -> t, (a, b) -> a, LinkedHashMap::new));
        boolean declared = !config.tools().isEmpty() || search.isPresent() || !mcpTools.isEmpty();
        boolean refuses = toolSupport.refusesTools(config.model());
        if (declared && refuses) {
            return LlmFailures.toolsNotSupported(null);
        }
        List<ToolSpecification> tools = new ArrayList<>(config.tools());
        if (!refuses) {
            systemTools.definitions().stream()
                    .filter(t -> config.systemTools().allows(t.name()))
                    .forEach(t -> tools.add(SchemaConverter.toSpecification(t)));
            internalTools.definitions().stream()
                    .filter(t -> config.internalTools().allows(t.name()))
                    .forEach(t -> tools.add(SchemaConverter.toSpecification(t)));
            flowTools.definitions(config.flowTools()).forEach(t -> tools.add(SchemaConverter.toSpecification(t)));
            search.ifPresent(t -> tools.add(SchemaConverter.toSpecification(t)));
            // A flow renamed after the assistant was saved may have taken the name
            Set<String> taken = tools.stream().map(ToolSpecification::name).collect(Collectors.toSet());
            mcpTools.keySet().removeAll(taken);
            mcpTools.values().forEach(t -> tools.add(t.specification()));
        }
        boolean retriedWithoutTools = false;
        Set<String> dynamicNames = config.tools().stream().map(ToolSpecification::name).collect(Collectors.toSet());

        int rounds = ctx.initialRounds();
        TokenUsage usage = null;
        BigDecimal cost = BigDecimal.ZERO;
        String model = null;
        while (true) {
            if (ctx.cancelled()) {
                return new RunOutcome.CancelledOutcome("", usage, rounds, model, cost);
            }

            ChatResponse response;
            // What the model wrote in this call, kept when it is stopped. Written by the provider's thread
            StringBuffer written = new StringBuffer();
            long start = System.nanoTime();
            AtomicLong firstPiece = new AtomicLong();
            try {
                List<ChatMessage> messages = MessageMapper.toChatMessages(config.instructions(),
                        conversations.messages(threadId), media::base64);
                LlmResult result = gateway.stream(config.model(), messages, tools, config.options(), piece -> {
                    written.append(piece);
                    firstPiece.compareAndSet(0, System.nanoTime());
                    if (ctx.listener() != null) {
                        ctx.listener().onDelta(piece);
                    }
                }, ctx.cancel());
                response = result.response();
                model = response.modelName() != null ? response.modelName() : result.modelName();
                CallCost callCost = auditCall(threadId, ctx, result.providerId() + ":" + model, config.model(), start,
                        firstPiece.get(), response.tokenUsage(),
                        response.aiMessage().hasToolExecutionRequests() ? "tool_call" : "message", null);
                cost = CallCost.plus(cost, callCost == null ? null : callCost.total());
            } catch (ApiException e) {
                auditCall(threadId, ctx, config.model(), null, start, firstPiece.get(), null, "error", e.getCode());
                throw e;
            } catch (StreamCancelledException e) {
                auditCall(threadId, ctx, config.model(), null, start, firstPiece.get(), null, "cancelled", null);
                return interrupted(threadId, ctx, written.toString(), usage, rounds, model);
            } catch (RuntimeException e) {
                if (!tools.isEmpty() && ToolSupport.isRefusal(e)) {
                    toolSupport.markRefused(config.model());
                    if (declared || retriedWithoutTools) {
                        auditCall(threadId, ctx, config.model(), null, start, firstPiece.get(), null, "error",
                                LlmFailures.TOOLS_NOT_SUPPORTED);
                        return LlmFailures.toolsNotSupported(usage);
                    }
                    log.info("Model {} takes no tools; calling it again without the system tools", config.model());
                    auditCall(threadId, ctx, config.model(), null, start, firstPiece.get(), null, "error",
                            LlmFailures.TOOLS_NOT_SUPPORTED);
                    tools.clear();
                    retriedWithoutTools = true;
                    continue;
                }
                RunOutcome failure = LlmFailures.classify(e, usage, config.model());
                auditCall(threadId, ctx, config.model(), null, start, firstPiece.get(), null, "error",
                        failure instanceof RunOutcome.FailedOutcome f ? f.code() : "server_error");
                return failure;
            }
            usage = TokenUsage.sum(usage, response.tokenUsage());

            AiMessage ai = response.aiMessage();
            if (ctx.cancelled()) {
                return interrupted(threadId, ctx, ai.text(), usage, rounds, model);
            }
            if (response.finishReason() == FinishReason.LENGTH) {
                // Tools asked for in a cut answer are not run: their arguments may be cut too
                String text = recordIncomplete(threadId, ctx, ai.text(), StoredMessage.MAX_TOKENS);
                return new RunOutcome.IncompleteOutcome(StoredMessage.MAX_TOKENS, text, usage, rounds, model, cost);
            }
            if (!ai.hasToolExecutionRequests()) {
                String text = ai.text() == null ? "" : ai.text();
                List<MessageImage> images = generatedSinceLastVisible(threadId);
                conversations.append(threadId, StoredMessage.assistantText(threadId, text, ctx.runId(), ctx.assistantId(), images));
                return new RunOutcome.MessageOutcome(text, usage, rounds, model, images, cost);
            }

            String turnId = Ids.newId("turn_");
            List<ToolCall> calls = ai.toolExecutionRequests().stream().map(AgentRunner::toToolCall).toList();
            conversations.append(threadId, StoredMessage.assistantToolCalls(
                    threadId, ai.text(), calls, turnId, ctx.runId(), ctx.assistantId()));

            List<ToolCall> pending = new ArrayList<>();
            for (ToolCall call : calls) {
                if (ctx.cancelled()) {
                    // A cancelled run starts no other tool
                    record(threadId, call, NOT_EXECUTED, turnId, ctx);
                } else if (systemTools.isSystem(call.name()) && config.systemTools().allows(call.name())) {
                    long toolStart = System.nanoTime();
                    String result = executeSystemTool(call);
                    auditTool(threadId, ctx, call.name(), "system", millisSince(toolStart));
                    record(threadId, call, result, turnId, ctx);
                } else if (internalTools.isInternal(call.name()) && config.internalTools().allows(call.name())) {
                    long toolStart = System.nanoTime();
                    runInternalTool(threadId, call, turnId, ctx);
                    auditTool(threadId, ctx, call.name(), "internal", millisSince(toolStart));
                } else if (config.flowTools().allows(call.name()) && flowTools.isFlow(call.name())) {
                    // One at a time, in the order the model asked
                    long toolStart = System.nanoTime();
                    String result = executeFlowTool(threadId, call, ctx);
                    auditTool(threadId, ctx, call.name(), "flow", millisSince(toolStart));
                    record(threadId, call, result, turnId, ctx);
                } else if (search.isPresent() && KnowledgeTools.NAME.equals(call.name())) {
                    long toolStart = System.nanoTime();
                    String result = knowledge.search(config.knowledge(), call.argumentsJson(),
                            new KnowledgeTools.Call(threadId, ctx.runId(), ctx.assistantId()));
                    auditTool(threadId, ctx, call.name(), "internal", millisSince(toolStart));
                    record(threadId, call, result, turnId, ctx);
                } else if (mcpTools.containsKey(call.name())) {
                    McpTools.Tool tool = mcpTools.get(call.name());
                    long toolStart = System.nanoTime();
                    McpTools.Result result = mcp.call(tool, call.argumentsJson(), ctx::cancelled);
                    audit.record(AuditEvent.of(AuditEvent.TOOL_CALL).withScope(threadId, ctx.runId(), ctx.assistantId())
                            .withTool(call.name(), millisSince(toolStart)).withOutcome(AuditEvent.MCP, result.errorCode())
                            .withDetail(Map.of("server_id", tool.serverId(), "server_label", tool.serverLabel())));
                    record(threadId, call, result.text(), turnId, ctx);
                } else if (dynamicNames.contains(call.name())) {
                    auditTool(threadId, ctx, call.name(), "client", null);
                    pending.add(call);
                } else {
                    auditTool(threadId, ctx, call.name(), "unknown", null);
                    record(threadId, call, "Unknown tool '" + call.name() + "'.", turnId, ctx);
                }
            }
            if (!pending.isEmpty() && !ctx.cancelled()) {
                return new RunOutcome.ToolCallsOutcome(pending, usage, rounds);
            }

            rounds++;
            if (rounds > maxToolRounds) {
                String notice = "Stopped: the tool round limit (" + maxToolRounds + ") was reached.";
                conversations.append(threadId, StoredMessage.assistantText(threadId, notice, ctx.runId(), ctx.assistantId()));
                return new RunOutcome.IncompleteOutcome("max_tool_rounds", notice, usage, rounds, model, cost);
            }
        }
    }

    private RunOutcome interrupted(String threadId, RunContext ctx, String written, TokenUsage usage, int rounds,
                                   String model) {
        String text = recordIncomplete(threadId, ctx, written, StoredMessage.RUN_CANCELLED);
        // The stopped call was paid, but the provider did not say how much
        return new RunOutcome.CancelledOutcome(text, usage, rounds, model, null);
    }

    /** Records what there is of an answer, if anything, and returns it. */
    private String recordIncomplete(String threadId, RunContext ctx, String text, String reason) {
        if (text == null || text.isBlank()) {
            return "";
        }
        conversations.append(threadId, StoredMessage.assistantText(threadId, text, ctx.runId(), ctx.assistantId(),
                generatedSinceLastVisible(threadId)).incomplete(reason));
        return text;
    }

    /**
     * Records the call with its cost at today's price: of the model asked for ({@code requested}, alias
     * resolved), or of the one that answered when none was asked for; returns the cost, null when unknown.
     * {@code firstPiece}: nanoTime of the first streamed piece, 0 when none (TTFT is then the latency).
     */
    private CallCost auditCall(String threadId, RunContext ctx, String model, String requested, long start,
                               long firstPiece, TokenUsage usage, String outcome, String errorCode) {
        long latencyMs = millisSince(start);
        Integer prompt = usage == null ? null : usage.inputTokenCount();
        Integer completion = usage == null ? null : usage.outputTokenCount();
        CallCost cost = null;
        if (usage != null) {
            ModelPricing pricing = prices.pricing(requested != null ? requested : model);
            cost = CallCost.of(pricing, prompt, completion);
        }
        audit.record(AuditEvent.of(AuditEvent.LLM_CALL).withScope(threadId, ctx.runId(), ctx.assistantId())
                .withCall(model, latencyMs, prompt, completion, usage == null ? null : usage.totalTokenCount())
                .withTtft(firstPiece == 0 ? latencyMs : (firstPiece - start) / 1_000_000)
                .withOutcome(outcome, errorCode)
                .withCost(cost == null ? null : cost.total(), cost == null ? null : cost.input(),
                        cost == null ? null : cost.output()));
        return cost;
    }

    /** {@code kind}: system, internal or flow (run here, with the duration), client (returned to the caller) or unknown. */
    private void auditTool(String threadId, RunContext ctx, String name, String kind, Long latencyMs) {
        audit.record(AuditEvent.of(AuditEvent.TOOL_CALL).withScope(threadId, ctx.runId(), ctx.assistantId())
                .withTool(name, latencyMs).withOutcome(kind, null));
    }

    private static long millisSince(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private String executeFlowTool(String threadId, ToolCall call, RunContext ctx) {
        try {
            return flowTools.execute(call.name(), call.argumentsJson(),
                    new FlowTools.Call(threadId, ctx.runId(), call.id(), ctx::cancelled));
        } catch (RuntimeException e) {
            log.warn("Flow tool {} failed outside its nodes", call.name(), e);
            return "{\"error\":\"The flow could not run.\"}";
        }
    }

    private String executeSystemTool(ToolCall call) {
        try {
            return systemTools.execute(call.name(), call.argumentsJson());
        } catch (RuntimeException e) {
            return "Error: " + e.getMessage();
        }
    }

    /**
     * Runs an internal tool: its media goes to the media store, and its result (text plus a line with
     * the media ids, never the bytes) is recorded with references to that media.
     */
    private void runInternalTool(String threadId, ToolCall call, String turnId, RunContext ctx) {
        InternalToolResult result;
        try {
            result = internalTools.execute(call.name(),
                    new InternalToolCall(threadId, call.argumentsJson(), imagesSinceLastUserMessage(threadId)));
        } catch (RuntimeException e) {
            result = InternalToolResult.failure(e.getMessage() == null ? "the tool failed." : e.getMessage());
        }
        List<MessageImage> stored = new ArrayList<>();
        for (GeneratedMedia generated : result.media()) {
            MediaItem item = mediaStore.save(threadId, generated.kind(), generated.mimeType(), generated.bytes());
            stored.add(MessageImage.stored(item.mimeType(), item.id()));
        }
        String text = stored.isEmpty() ? result.text() : result.text() + "\nGenerated: "
                + stored.stream().map(i -> i.mediaId() + " (" + i.mimeType() + ")").collect(Collectors.joining(", "));
        conversations.append(threadId, StoredMessage.toolResult(threadId, call, text, turnId, ctx.runId(), stored));
    }

    /** Images of tool results since the last user message (the per-message limit of internal tools). */
    private int imagesSinceLastUserMessage(String threadId) {
        List<StoredMessage> history = conversations.messages(threadId);
        int count = 0;
        for (int i = history.size() - 1; i >= 0 && history.get(i).role() != StoredMessage.Role.USER; i--) {
            if (history.get(i).role() == StoredMessage.Role.TOOL) {
                count += history.get(i).images().size();
            }
        }
        return count;
    }

    /** Images of tool results after the last visible message, in order: they go with the answer being recorded. */
    private List<MessageImage> generatedSinceLastVisible(String threadId) {
        List<StoredMessage> history = conversations.messages(threadId);
        int start = history.size();
        while (start > 0 && !history.get(start - 1).visible()) {
            start--;
        }
        return history.subList(start, history.size()).stream()
                .filter(m -> m.role() == StoredMessage.Role.TOOL)
                .flatMap(m -> m.images().stream())
                .toList();
    }

    private void record(String threadId, ToolCall call, String result, String turnId, RunContext ctx) {
        conversations.append(threadId, StoredMessage.toolResult(threadId, call, result, turnId, ctx.runId()));
    }

    private static ToolCall toToolCall(ToolExecutionRequest request) {
        String id = request.id() == null || request.id().isBlank() ? Ids.newId("call_") : request.id();
        return new ToolCall(id, request.name(), request.arguments());
    }
}
