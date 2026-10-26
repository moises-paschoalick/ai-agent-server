package com.agentcore.services;

import com.agentcore.dto.ChatReply;
import com.agentcore.dto.ToolResultRequest;
import com.agentcore.engine.AgentRunner;
import com.agentcore.engine.LlmFailures;
import com.agentcore.engine.RunConfig;
import com.agentcore.engine.RunContext;
import com.agentcore.engine.RunOutcome;
import com.agentcore.errors.ConflictException;
import com.agentcore.errors.ValidationException;
import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.StoredMessage;
import com.agentcore.memory.ToolCall;
import com.agentcore.tools.ToolService;
import dev.langchain4j.model.output.TokenUsage;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

/**
 * Sync chat contract: /chat runs the agent; a client tool call is delivered one at a time and
 * /tools/result records its output and resumes the conversation once every call has a result.
 */
@Service
public class ChatService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ConversationStore conversations;
    private final AgentRunner runner;
    private final ToolService tools;
    private final ChatSettings settings;

    public ChatService(ConversationStore conversations, AgentRunner runner, ToolService tools, ChatSettings settings) {
        this.conversations = conversations;
        this.runner = runner;
        this.tools = tools;
        this.settings = settings;
    }

    public ChatReply chat(String conversationId, String prompt) {
        conversations.closePendingToolCalls(conversationId, AgentRunner.NOT_EXECUTED);
        conversations.append(conversationId, StoredMessage.user(conversationId, prompt));
        return execute(conversationId, 0);
    }

    public ChatReply toolResult(ToolResultRequest request) {
        String conversationId = request.conversationId();
        List<ToolCall> pending = conversations.pendingToolCalls(conversationId);
        if (request.toolOutput() == null) {
            throw new ValidationException("tool_output is required (use \"\" for an empty result)");
        }
        if (request.toolName() == null) {
            throw new ValidationException("tool_name is required");
        }
        if (pending.isEmpty()) {
            throw new ConflictException("No pending tool call in conversation '" + conversationId + "'.");
        }
        ToolCall call = request.toolCallId() == null ? pending.getFirst() : pending.stream()
                .filter(c -> c.id().equals(request.toolCallId()))
                .findFirst()
                .orElseThrow(() -> new ConflictException("Tool call '" + request.toolCallId() + "' is not pending."));
        if (!call.name().equals(request.toolName())) {
            throw new ValidationException("tool_name '" + request.toolName() + "' does not match the pending tool call '"
                    + call.name() + "' (" + call.id() + ").");
        }

        conversations.appendToolResult(conversationId, call, request.toolOutput());

        List<ToolCall> remaining = conversations.pendingToolCalls(conversationId);
        if (!remaining.isEmpty()) {
            return toolCallReply(remaining.getFirst());
        }
        return execute(conversationId, conversations.toolRoundsSinceLastUserMessage(conversationId));
    }

    private ChatReply execute(String conversationId, int initialRounds) {
        long start = System.nanoTime();
        RunOutcome outcome = runner.run(conversationId,
                new RunConfig(settings.systemPrompt(), settings.model(), tools.dynamicSpecifications()),
                new RunContext(null, null, () -> false, initialRounds));
        long latencyMs = (System.nanoTime() - start) / 1_000_000;

        return switch (outcome) {
            case RunOutcome.MessageOutcome message ->
                    ChatReply.MessageReply.of(message.text(), metadata(latencyMs, message.usage(), message.model()));
            case RunOutcome.ToolCallsOutcome calls -> toolCallReply(calls.pending().getFirst());
            case RunOutcome.IncompleteOutcome incomplete ->
                    ChatReply.MessageReply.of(incomplete.text(), metadata(latencyMs, incomplete.usage(), incomplete.model()));
            case RunOutcome.FailedOutcome failed -> throw LlmFailures.toApiException(failed);
            case RunOutcome.CancelledOutcome cancelled -> throw new IllegalStateException("Sync chat cannot be cancelled");
        };
    }

    private static ChatReply.Metadata metadata(long latencyMs, TokenUsage usage, String model) {
        int total = usage == null || usage.totalTokenCount() == null ? 0 : usage.totalTokenCount();
        return new ChatReply.Metadata(latencyMs, total, model);
    }

    private static ChatReply.ToolCallReply toolCallReply(ToolCall call) {
        return ChatReply.ToolCallReply.of(call.name(), toolInput(call.argumentsJson()), call.id());
    }

    private static Object toolInput(String argumentsJson) {
        try {
            return MAPPER.readTree(argumentsJson == null || argumentsJson.isBlank() ? "{}" : argumentsJson);
        } catch (RuntimeException e) {
            return argumentsJson;
        }
    }
}
