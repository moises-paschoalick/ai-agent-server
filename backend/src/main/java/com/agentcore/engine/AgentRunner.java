package com.agentcore.engine;

import com.agentcore.common.Ids;
import com.agentcore.errors.ApiException;
import com.agentcore.llm.CallOptions;
import com.agentcore.llm.LlmGateway;
import com.agentcore.llm.LlmResult;
import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.StoredMessage;
import com.agentcore.memory.ToolCall;
import com.agentcore.tools.SchemaConverter;
import com.agentcore.tools.SystemToolExecutor;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The agent loop: sends the history and tools to the model, runs system tools on the server
 * and repeats, and stops on text, on client (dynamic) tool calls, on the round limit or on a
 * typed failure. Everything that happens is recorded in the conversation.
 */
@Component
public class AgentRunner {

    public static final String NOT_EXECUTED = "Tool call not executed.";

    private final ConversationStore conversations;
    private final LlmGateway gateway;
    private final SystemToolExecutor systemTools;
    private final int maxToolRounds;

    @Autowired
    public AgentRunner(ConversationStore conversations, LlmGateway gateway, SystemToolExecutor systemTools,
                       @Value("${agent.engine.max-tool-rounds:10}") int maxToolRounds) {
        this.conversations = conversations;
        this.gateway = gateway;
        this.systemTools = systemTools;
        this.maxToolRounds = maxToolRounds;
    }

    public RunOutcome run(String threadId, RunConfig config, RunContext ctx) {
        conversations.messages(threadId);

        List<ToolSpecification> tools = new ArrayList<>(config.tools());
        systemTools.definitions().stream()
                .filter(t -> config.systemTools().allows(t.name()))
                .forEach(t -> tools.add(SchemaConverter.toSpecification(t)));
        Set<String> dynamicNames = config.tools().stream().map(ToolSpecification::name).collect(Collectors.toSet());

        int rounds = ctx.initialRounds();
        TokenUsage usage = null;
        String model = null;
        while (true) {
            if (ctx.cancelRequested().getAsBoolean()) {
                return new RunOutcome.CancelledOutcome(usage);
            }

            ChatResponse response;
            try {
                LlmResult result = gateway.chat(config.model(),
                        MessageMapper.toChatMessages(config.instructions(), conversations.messages(threadId)),
                        tools, config.options());
                response = result.response();
                model = response.modelName() != null ? response.modelName() : result.modelName();
            } catch (ApiException e) {
                throw e;
            } catch (RuntimeException e) {
                return LlmFailures.classify(e, usage);
            }
            usage = TokenUsage.sum(usage, response.tokenUsage());

            if (ctx.cancelRequested().getAsBoolean()) {
                return new RunOutcome.CancelledOutcome(usage);
            }

            AiMessage ai = response.aiMessage();
            if (!ai.hasToolExecutionRequests()) {
                String text = ai.text() == null ? "" : ai.text();
                conversations.append(threadId, StoredMessage.assistantText(threadId, text, ctx.runId(), ctx.assistantId()));
                return new RunOutcome.MessageOutcome(text, usage, rounds, model);
            }

            String turnId = Ids.newId("turn_");
            List<ToolCall> calls = ai.toolExecutionRequests().stream().map(AgentRunner::toToolCall).toList();
            conversations.append(threadId, StoredMessage.assistantToolCalls(
                    threadId, ai.text(), calls, turnId, ctx.runId(), ctx.assistantId()));

            List<ToolCall> pending = new ArrayList<>();
            for (ToolCall call : calls) {
                if (systemTools.isSystem(call.name()) && config.systemTools().allows(call.name())) {
                    record(threadId, call, executeSystemTool(call), turnId, ctx);
                } else if (dynamicNames.contains(call.name())) {
                    pending.add(call);
                } else {
                    record(threadId, call, "Unknown tool '" + call.name() + "'.", turnId, ctx);
                }
            }
            if (!pending.isEmpty()) {
                return new RunOutcome.ToolCallsOutcome(pending, usage, rounds);
            }

            rounds++;
            if (rounds > maxToolRounds) {
                String notice = "Stopped: the tool round limit (" + maxToolRounds + ") was reached.";
                conversations.append(threadId, StoredMessage.assistantText(threadId, notice, ctx.runId(), ctx.assistantId()));
                return new RunOutcome.IncompleteOutcome("max_tool_rounds", notice, usage, rounds, model);
            }
        }
    }

    private String executeSystemTool(ToolCall call) {
        try {
            return systemTools.execute(call.name(), call.argumentsJson());
        } catch (RuntimeException e) {
            return "Error: " + e.getMessage();
        }
    }

    private void record(String threadId, ToolCall call, String result, String turnId, RunContext ctx) {
        conversations.append(threadId, StoredMessage.toolResult(threadId, call, result, turnId, ctx.runId()));
    }

    private static ToolCall toToolCall(ToolExecutionRequest request) {
        String id = request.id() == null || request.id().isBlank() ? Ids.newId("call_") : request.id();
        return new ToolCall(id, request.name(), request.arguments());
    }
}
