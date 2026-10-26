package com.agentcore.services;

import com.agentcore.dto.ChatResponseDTO;
import com.agentcore.engine.AgentRunner;
import com.agentcore.engine.LlmFailures;
import com.agentcore.engine.RunConfig;
import com.agentcore.engine.RunContext;
import com.agentcore.engine.RunOutcome;
import com.agentcore.memory.ConversationStore;
import com.agentcore.memory.StoredMessage;
import com.agentcore.memory.ToolCall;
import com.agentcore.tools.ToolService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.stream.Collectors;

/**
 * Sync chat: records the user message and runs the agent with the default model, the global
 * system prompt and the tool catalog. Client tools are not supported here yet (feature 005).
 */
@Service
public class ChatService {

    private final ConversationStore conversations;
    private final AgentRunner runner;
    private final ToolService tools;
    private final String systemPrompt;

    public ChatService(ConversationStore conversations, AgentRunner runner, ToolService tools,
                       @Value("${agent.chat.system-prompt:}") String systemPrompt) {
        this.conversations = conversations;
        this.runner = runner;
        this.tools = tools;
        this.systemPrompt = systemPrompt;
    }

    public ChatResponseDTO processPrompt(String conversationId, String prompt) {
        conversations.closePendingToolCalls(conversationId, AgentRunner.NOT_EXECUTED);
        conversations.append(conversationId, StoredMessage.user(conversationId, prompt));

        RunOutcome outcome = runner.run(conversationId,
                new RunConfig(systemPrompt, null, tools.dynamicSpecifications()), RunContext.sync());

        return new ChatResponseDTO(switch (outcome) {
            case RunOutcome.MessageOutcome message -> message.text();
            case RunOutcome.ToolCallsOutcome calls -> "The model asked for the client tool '"
                    + calls.pending().stream().map(ToolCall::name).collect(Collectors.joining("', '"))
                    + "', which /chat does not support yet.";
            case RunOutcome.IncompleteOutcome incomplete -> incomplete.text();
            case RunOutcome.FailedOutcome failed -> throw LlmFailures.toApiException(failed);
            case RunOutcome.CancelledOutcome cancelled -> throw new IllegalStateException("Sync chat cannot be cancelled");
        });
    }
}
