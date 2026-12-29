package ai.agent.runs;

import ai.agent.audit.ApiCallScope;
import ai.agent.audit.AuditContext;
import ai.agent.security.ApiKeys;

import ai.agent.common.Ids;
import ai.agent.assistants.AssistantTool;
import ai.agent.assistants.FileSearch;
import ai.agent.assistants.McpItem;
import ai.agent.engine.AgentRunner;
import ai.agent.engine.RunOutcome;
import ai.agent.llm.CancelSignal;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.ToolCall;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.StringNode;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The runs of POST /chat and /tools/result: one per message, with {@code metadata.source} playground and entry chat; the
 * origin is playground for the playground key and api for a client's key. Recognised by the entry, which the client cannot
 * set (the metadata only for runs stored before it),
 * stored like a /v1 run so its steps can be read. They never block a thread and never expire: a new message, or a /v1
 * message or run, closes one left waiting for client tools. Call these under the thread lock, except {@link #stop}.
 */
@Component
public class PlaygroundRuns {

    public static final String SOURCE = "playground";
    public static final String SOURCE_KEY = "source";
    public static final String USER_MESSAGE_KEY = "user_message_id";

    private final RunStore runs;
    private final ConversationStore conversations;
    private final Clock clock;
    private final ThreadLocks locks;
    private final ApiKeys keys;

    public PlaygroundRuns(RunStore runs, ConversationStore conversations, Clock clock, ThreadLocks locks, ApiKeys keys) {
        this.locks = locks;
        this.keys = keys;
        this.runs = runs;
        this.conversations = conversations;
        this.clock = clock;
    }

    /** A run of POST /chat: by its entry, or by {@code metadata.source} for a run stored before the entry existed. */
    public static boolean isPlayground(Run run) {
        if (run.entry() != null) {
            return Run.ENTRY_CHAT.equals(run.entry());
        }
        return SOURCE.equals(run.metadata().get(SOURCE_KEY));
    }

    /** The origin of a /chat run created now: playground for the playground key, else api. */
    String originOf(String caller) {
        return keys.isPlaygroundCaller(caller) ? Run.ORIGIN_PLAYGROUND : Run.ORIGIN_API;
    }

    /** A new run in progress for the message {@code userMessageId}. */
    public Run start(String threadId, String assistantId, String model, String instructions, List<AssistantTool> tools, FileSearch fileSearch, List<McpItem> mcp,
                     Double temperature, Double topP, boolean parallelToolCalls, String userMessageId) {
        long now = now();
        String caller = AuditContext.caller();
        Run run = new Run(Ids.newId("run_"), threadId, assistantId, now, RunStatus.IN_PROGRESS, List.of(), null, null, now,
                null, null, null, null, model, instructions, tools,
                Map.of(SOURCE_KEY, SOURCE, USER_MESSAGE_KEY, userMessageId), null, temperature, topP,
                StringNode.valueOf("auto"), parallelToolCalls, originOf(caller), Run.ENTRY_CHAT, caller, userMessageId, fileSearch, mcp);
        runs.save(run);
        ApiCallScope.run(threadId, run.id());
        return run;
    }

    /** The playground run of the thread waiting for client tool results. */
    public Optional<Run> paused(String threadId) {
        return runs.forThread(threadId).stream()
                .filter(PlaygroundRuns::isPlayground)
                .filter(r -> r.status() == RunStatus.REQUIRES_ACTION)
                .reduce((first, second) -> second);
    }

    /** Ends a paused playground run as cancelled and closes its pending tool calls: something else goes on the thread. */
    public void closePaused(String threadId) {
        paused(threadId).ifPresent(run -> cancel(run, AgentRunner.NOT_EXECUTED));
    }

    private Run cancel(Run run, String toolResult) {
        conversations.closePendingToolCalls(run.threadId(), toolResult);
        Run next = run.withStatus(RunStatus.CANCELLED).withCancelledAt(now()).withRequiredToolCalls(List.of());
        runs.save(next);
        return next;
    }

    /** Stops the playground run of the thread, as {@link #stop(Run)}; empty when none is running or waiting. */
    public Optional<Run> stop(String threadId) {
        return runs.forThread(threadId).stream()
                .filter(PlaygroundRuns::isPlayground)
                .filter(r -> r.status() == RunStatus.IN_PROGRESS || r.status() == RunStatus.REQUIRES_ACTION)
                .reduce((first, second) -> second)
                .flatMap(this::stop);
    }

    /**
     * Stops a playground run and returns it as it is now; empty when it has already ended. The chat holds the thread
     * lock until it answers, so a run in progress only gets the signal (it is returned as cancelling, which is not
     * stored: the chat stores cancelled). One waiting for client tools ends here.
     */
    public Optional<Run> stop(Run run) {
        Run current = runs.find(run.id()).orElse(run);
        if (current.status() == RunStatus.REQUIRES_ACTION) {
            // Under the lock, unless a tool result has just taken it and the run goes on
            Optional<Run> ended = locks.tryLock(run.threadId(), () -> runs.find(run.id())
                    .filter(r -> r.status() == RunStatus.REQUIRES_ACTION)
                    .map(r -> cancel(r, RunWorker.CANCELLED_RESULT)));
            if (ended.isPresent()) {
                return ended;
            }
            current = runs.find(run.id()).orElse(run);
        }
        if (current.status().isTerminal()) {
            return Optional.empty();
        }
        runs.cancelSignal(run.id()).cancel();
        return Optional.of(current.withStatus(RunStatus.CANCELLING));
    }

    /** The signal that stops the run. */
    public CancelSignal cancelSignal(Run run) {
        return runs.cancelSignal(run.id());
    }

    /** A result arrived but others are missing: the run keeps waiting for those. */
    public Run stillWaiting(Run run, List<ToolCall> remaining) {
        Run next = run.withRequiredToolCalls(remaining);
        runs.save(next);
        return next;
    }

    /** Every result arrived: the same run goes on. */
    public Run resume(Run run) {
        Run next = run.withStatus(RunStatus.IN_PROGRESS).withRequiredToolCalls(List.of());
        runs.save(next);
        return next;
    }

    /** Stores how the execution ended; requires_action carries the pending client calls and no expiry. */
    public Run finish(Run run, RunOutcome outcome) {
        Run current = runs.find(run.id()).orElse(run);
        if (outcome instanceof RunOutcome.CancelledOutcome) {
            conversations.closePendingToolCalls(run.threadId(), RunWorker.CANCELLED_RESULT);
        }
        Run next = RunOutcomes.next(current, outcome, false, now(), null,
                outcome instanceof RunOutcome.ToolCallsOutcome ? conversations.pendingToolCalls(run.threadId()) : List.of());
        runs.save(next);
        return next;
    }

    /** An exception that is not an outcome ended the execution. */
    public void fail(Run run, String code, String message) {
        finish(run, new RunOutcome.FailedOutcome(code, message, null));
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }
}
