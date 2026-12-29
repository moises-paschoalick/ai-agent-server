package ai.agent.services;

import ai.agent.assistants.Assistant;
import ai.agent.assistants.AssistantRepository;
import ai.agent.assistants.AssistantToolPolicy;
import ai.agent.dto.ChatReply;
import ai.agent.dto.ToolResultRequest;
import ai.agent.engine.AgentRunner;
import ai.agent.media.MediaResolver;
import ai.agent.engine.LlmFailures;
import ai.agent.engine.InternalToolSelection;
import ai.agent.engine.RunConfig;
import ai.agent.engine.SystemToolSelection;
import ai.agent.engine.RunContext;
import ai.agent.engine.RunOutcome;
import ai.agent.engine.StreamListener;
import ai.agent.errors.ConflictException;
import ai.agent.errors.NotFoundException;
import ai.agent.llm.CallOptions;
import ai.agent.llm.CancelSignal;
import ai.agent.errors.ValidationException;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.MessageImage;
import ai.agent.memory.StoredMessage;
import ai.agent.memory.ToolCall;
import ai.agent.errors.ApiException;
import ai.agent.runs.PlaygroundRuns;
import ai.agent.runs.Run;
import ai.agent.runs.RunGuard;
import ai.agent.runs.ThreadLocks;
import ai.agent.tools.ToolService;
import dev.langchain4j.model.output.TokenUsage;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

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
    private final ThreadLocks locks;
    private final RunGuard guard;
    private final AssistantRepository assistants;
    private final AssistantToolPolicy toolPolicy;
    private final ChatFiles chatFiles;
    private final PlaygroundRuns playgroundRuns;

    public ChatService(ConversationStore conversations, AgentRunner runner, ToolService tools, ChatSettings settings,
                       ThreadLocks locks, RunGuard guard, AssistantRepository assistants, AssistantToolPolicy toolPolicy,
                       ChatFiles chatFiles, PlaygroundRuns playgroundRuns) {
        this.conversations = conversations;
        this.runner = runner;
        this.tools = tools;
        this.settings = settings;
        this.locks = locks;
        this.guard = guard;
        this.assistants = assistants;
        this.toolPolicy = toolPolicy;
        this.chatFiles = chatFiles;
        this.playgroundRuns = playgroundRuns;
    }

    /**
     * Holds the thread lock for the whole call and refuses while a /v1 run is active on the thread.
     * With an assistant id, this message runs with that assistant; the thread itself belongs to none.
     */
    public ChatReply chat(String conversationId, String prompt, String assistantId) {
        return chat(conversationId, prompt, assistantId, null);
    }

    /** With a {@code stream}, the model's text goes to it as it is generated (null: no streaming). */
    public ChatReply chat(String conversationId, String prompt, String assistantId, Stream stream) {
        return chat(conversationId, prompt, List.of(), ChatFiles.Request.NONE, assistantId, stream);
    }

    /**
     * User message with images and files, already validated. The files are read before the lock, which a slow model
     * would hold; what would refuse the message is checked first, so nothing is read (and paid) for nothing.
     */
    public ChatReply chat(String conversationId, String prompt, List<MessageImage> images, ChatFiles.Request files, String assistantId,
                          Stream stream) {
        conversations.thread(conversationId);
        List<ChatFiles.ReadFile> read;
        if (files.files().isEmpty()) {
            read = List.of();
        } else {
            guard.noActiveRunForMessage(conversationId);
            String id = blankToNull(assistantId);
            configFor(id, missing(id));
            read = chatFiles.read(files, conversationId, id);
        }
        return locks.withLock(conversationId, () -> {
            guard.noActiveRunForMessage(conversationId);
            return chatLocked(conversationId, prompt, images, read, assistantId, stream);
        });
    }

    public ChatReply toolResult(ToolResultRequest request) {
        return toolResult(request, null);
    }

    public ChatReply toolResult(ToolResultRequest request, Stream stream) {
        conversations.thread(request.conversationId());
        return locks.withLock(request.conversationId(), () -> {
            guard.noActiveRunForMessage(request.conversationId());
            return toolResultLocked(request, stream);
        });
    }

    private ChatReply chatLocked(String conversationId, String prompt, List<MessageImage> images, List<ChatFiles.ReadFile> files,
                                 String assistantId, Stream stream) {
        String id = blankToNull(assistantId);
        RunConfig config = configFor(id, missing(id));
        playgroundRuns.closePaused(conversationId);
        conversations.closePendingToolCalls(conversationId, AgentRunner.NOT_EXECUTED);
        StoredMessage user = StoredMessage.user(conversationId, prompt, images, chatFiles.store(conversationId, files));
        conversations.append(conversationId, user);
        // Every message of the playground is a run, so its steps (the tools called and how they went) can be read
        Assistant assistant = id == null ? null : assistants.find(id).orElse(null);
        Run run = playgroundRuns.start(conversationId, id, config.model(), config.instructions(),
                assistant == null ? List.of() : assistant.tools(), assistant == null ? null : assistant.fileSearch(),
                assistant == null ? null : assistant.mcp(),
                config.options().temperature(), config.options().topP(), !config.options().oneToolAtATime(), user.id());
        return execute(conversationId, id, config, 0, stream, run);
    }

    private static String blankToNull(String assistantId) {
        return assistantId == null || assistantId.isBlank() ? null : assistantId;
    }

    private static String missing(String assistantId) {
        return "No assistant found with id '" + assistantId + "'.";
    }

    /**
     * The assistant's configuration, read on every call so edits apply to the next message; with no
     * assistant, the global prompt, model and tool catalog. Resolved before anything is written, so
     * an unknown assistant leaves the history as it was.
     */
    private RunConfig configFor(String assistantId, String notFoundMessage) {
        if (assistantId == null) {
            return new RunConfig(settings.systemPrompt(), settings.model(), tools.dynamicSpecifications(),
                    CallOptions.defaults(), SystemToolSelection.all(), InternalToolSelection.all());
        }
        Assistant assistant = assistants.find(assistantId).orElseThrow(() -> new NotFoundException(notFoundMessage));
        AssistantToolPolicy.ExecutionTools executionTools = toolPolicy.resolve(assistant.tools(), assistant.fileSearch(), assistant.mcp());
        return new RunConfig(assistant.instructions(), assistant.model(), executionTools.clientTools(),
                new CallOptions(assistant.temperature(), assistant.topP(), null, !assistant.parallel()), executionTools.systemTools(),
                executionTools.internalTools(), executionTools.flowTools(), executionTools.knowledge(), executionTools.mcp());
    }

    private ChatReply toolResultLocked(ToolResultRequest request, Stream stream) {
        String conversationId = request.conversationId();
        // the turn that asked for the tool keeps its assistant, as a run does until its tool outputs arrive
        String assistantId = conversations.toolCallAssistant(conversationId);
        RunConfig config = configFor(assistantId,
                "The assistant '" + assistantId + "' that requested this tool call no longer exists.");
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

        // The run that asked for the tool goes on (none for a thread paused before playground runs existed)
        Run run = playgroundRuns.paused(conversationId).orElse(null);
        List<ToolCall> remaining = conversations.pendingToolCalls(conversationId);
        if (!remaining.isEmpty()) {
            if (run != null) {
                playgroundRuns.stillWaiting(run, remaining);
            }
            return toolCallReply(remaining.getFirst());
        }
        return execute(conversationId, assistantId, config, conversations.toolRoundsSinceLastUserMessage(conversationId), stream,
                run == null ? null : playgroundRuns.resume(run));
    }

    /**
     * Runs the agent; with a {@code stream}, model text goes to it as it is generated. TTFT is the
     * time from here to the first piece of text (the whole latency without streaming).
     */
    private ChatReply execute(String conversationId, String assistantId, RunConfig config, int initialRounds, Stream stream, Run run) {
        long start = System.nanoTime();
        AtomicLong firstPiece = new AtomicLong();
        StreamListener listener = stream == null ? null : piece -> {
            firstPiece.compareAndSet(0, System.nanoTime());
            stream.listener().onDelta(piece);
        };
        CancelSignal cancel = run == null ? new CancelSignal() : playgroundRuns.cancelSignal(run);
        RunOutcome outcome;
        // The client of the stream leaving stops the run, as Stop does
        try (CancelSignal.Registration ignored = stream == null ? () -> { } : stream.gone().onCancel(cancel::cancel)) {
            outcome = runner.run(conversationId, config, new RunContext(run == null ? null : run.id(), assistantId, cancel,
                    initialRounds, listener));
        } catch (ApiException e) {
            if (run != null) {
                playgroundRuns.fail(run, e.getCode(), e.getMessage());
            }
            throw e;
        } catch (RuntimeException e) {
            if (run != null) {
                playgroundRuns.fail(run, "server_error", "Internal server error.");
            }
            throw e;
        }
        if (run != null) {
            playgroundRuns.finish(run, outcome);
        }
        long end = System.nanoTime();
        long latencyMs = (end - start) / 1_000_000;
        long ttftMs = ((firstPiece.get() == 0 ? end : firstPiece.get()) - start) / 1_000_000;

        return switch (outcome) {
            case RunOutcome.MessageOutcome message ->
                    ChatReply.MessageReply.of(message.text(), metadata(latencyMs, ttftMs, message.usage(), message.model(), message.costUsd()),
                            message.images().stream().map(MediaResolver::historyUrl).toList());
            case RunOutcome.ToolCallsOutcome calls -> toolCallReply(calls.pending().getFirst());
            case RunOutcome.IncompleteOutcome incomplete ->
                    ChatReply.MessageReply.incomplete(incomplete.text(),
                            metadata(latencyMs, ttftMs, incomplete.usage(), incomplete.model(), incomplete.costUsd()),
                            // The round limit answers with a notice, not with a cut text
                            StoredMessage.MAX_TOKENS.equals(incomplete.reason()) ? incomplete.reason() : null);
            case RunOutcome.FailedOutcome failed -> throw LlmFailures.toApiException(failed);
            case RunOutcome.CancelledOutcome cancelled ->
                    ChatReply.MessageReply.incomplete(cancelled.text(),
                            metadata(latencyMs, ttftMs, cancelled.usage(), cancelled.model(), cancelled.costUsd()),
                            StoredMessage.RUN_CANCELLED);
        };
    }

    private static ChatReply.Metadata metadata(long latencyMs, long ttftMs, TokenUsage usage, String model,
                                               BigDecimal costUsd) {
        return new ChatReply.Metadata(latencyMs, ttftMs, count(usage == null ? null : usage.totalTokenCount()), model,
                count(usage == null ? null : usage.inputTokenCount()),
                count(usage == null ? null : usage.outputTokenCount()), costUsd);
    }

    private static int count(Integer tokens) {
        return tokens == null ? 0 : tokens;
    }

    /** Where the text of a streamed answer goes, and the signal that its reader is {@code gone}. */
    public record Stream(StreamListener listener, CancelSignal gone) {}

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
