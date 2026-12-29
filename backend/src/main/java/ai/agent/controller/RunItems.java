package ai.agent.controller;

import ai.agent.api.v1.RunSteps;
import ai.agent.api.v1.dto.ListResponse;
import ai.agent.api.v1.dto.RunStepView;
import ai.agent.audit.AuditLog;
import ai.agent.engine.AgentRunner;
import ai.agent.errors.NotFoundException;
import ai.agent.errors.ValidationException;
import ai.agent.flows.FlowExecutionStore;
import ai.agent.memory.ConversationStore;
import ai.agent.memory.StoredMessage;
import ai.agent.runs.PlaygroundRuns;
import ai.agent.runs.Run;
import ai.agent.runs.RunStore;
import org.springframework.stereotype.Component;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * The items of the run lists of the Channels screen (playground and API): input, status, tools and the start of the
 * answer of each run, newest first, with the same paging.
 */
@Component
public class RunItems {

    static final int MAX_INPUT_CHARS = 2000;
    static final int MAX_ANSWER_CHARS = 300;
    private static final Set<String> NOT_RUN = Set.of(AgentRunner.NOT_EXECUTED, "Tool call cancelled.", "Tool call expired.");

    private final RunStore runs;
    private final ConversationStore conversations;
    private final RunSteps steps;

    public RunItems(RunStore runs, ConversationStore conversations, AuditLog audit, FlowExecutionStore executions) {
        this.runs = runs;
        this.conversations = conversations;
        this.steps = new RunSteps(audit, executions);
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Input(String messageId, String text, Boolean inputTruncated, int images, int files, int earlierMessages) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Tools(int count, int failed, List<String> names) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Usage(int promptTokens, int completionTokens, int totalTokens) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record LastError(String code, String message) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Item(String runId, String threadId, String assistantId, String status, String model, long createdAt,
                       Long completedAt, Usage usage, LastError lastError, String incompleteReason, Input input,
                       Tools tools, String answer) {}

    /**
     * One page of the runs of {@code origin}: {@code assistantId} is an id, {@code none} or empty; {@code before} must be a
     * run of the same origin. Each run becomes an item, then whatever {@code view} makes of it.
     */
    <T> ListResponse<T> page(String origin, String assistantId, String caller, Integer limit, String before,
                             BiFunction<Run, Item, T> view) {
        int size = limit == null ? 50 : limit;
        if (size < 1 || size > 100) {
            throw new ValidationException("limit must be between 1 and 100.", "limit");
        }
        RunStore.OriginQuery sameOrigin = new RunStore.OriginQuery(origin, null, false, null, null, 1);
        if (before != null && runs.find(before).filter(sameOrigin::matches).isEmpty()) {
            throw new ValidationException("No " + origin + " run found with id '" + before + "'.", "before");
        }
        boolean none = "none".equals(assistantId);
        String assistant = none || assistantId == null || assistantId.isBlank() ? null : assistantId;
        String key = caller == null || caller.isBlank() ? null : caller;
        List<Run> page = runs.byOrigin(new RunStore.OriginQuery(origin, assistant, none, key, before, size + 1));
        boolean hasMore = page.size() > size;
        page = hasMore ? page.subList(0, size) : page;

        Map<String, List<StoredMessage>> threads = new HashMap<>();
        List<T> items = new ArrayList<>();
        String first = null;
        String last = null;
        for (Run run : page) {
            List<StoredMessage> messages = threads.computeIfAbsent(run.threadId(), this::messagesOf);
            items.add(view.apply(run, item(run, messages)));
            first = first == null ? run.id() : first;
            last = run.id();
        }
        return new ListResponse<>("list", items, first, last, hasMore);
    }

    /** The thread's messages; none when the thread was deleted (its runs are kept in memory). */
    private List<StoredMessage> messagesOf(String threadId) {
        try {
            return conversations.messages(threadId);
        } catch (NotFoundException e) {
            return List.of();
        }
    }

    Item item(Run run, List<StoredMessage> messages) {
        // Older /chat runs keep it only in their metadata
        String userMessageId = run.userMessageId() != null ? run.userMessageId() : run.metadata().get(PlaygroundRuns.USER_MESSAGE_KEY);
        StoredMessage user = messages.stream().filter(m -> m.id().equals(userMessageId)).findFirst().orElse(null);
        Input input = null;
        if (user != null) {
            String text = user.content() == null ? "" : user.content();
            boolean cut = text.length() > MAX_INPUT_CHARS;
            input = new Input(user.id(), cut ? text.substring(0, MAX_INPUT_CHARS) : text, cut ? Boolean.TRUE : null,
                    user.images() == null ? 0 : user.images().size(), user.files() == null ? 0 : user.files().size(),
                    earlierMessages(messages, user));
        }
        String answer = messages.stream()
                .filter(m -> run.id().equals(m.runId()) && m.role() == StoredMessage.Role.ASSISTANT)
                .filter(m -> (m.toolCalls() == null || m.toolCalls().isEmpty()) && m.content() != null && !m.content().isBlank())
                .reduce((first, second) -> second)
                .map(m -> m.content().length() > MAX_ANSWER_CHARS ? m.content().substring(0, MAX_ANSWER_CHARS) : m.content())
                .orElse(null);
        return new Item(run.id(), run.threadId(), run.assistantId(), run.status().json(), run.model(), run.createdAt(),
                finishedAt(run), new Usage(run.usage().promptTokens(), run.usage().completionTokens(), run.usage().totalTokens()),
                run.lastError() == null ? null : new LastError(run.lastError().code(), run.lastError().message()),
                run.incompleteReason(), input, tools(run, messages), answer);
    }

    /**
     * The user messages before {@code user} that the run also answers: back to the previous answer of the assistant or
     * the start of the thread. Always 0 for /chat, where each message has its run.
     */
    static int earlierMessages(List<StoredMessage> messages, StoredMessage user) {
        int count = 0;
        for (int i = messages.indexOf(user) - 1; i >= 0; i--) {
            StoredMessage m = messages.get(i);
            if (m.role() == StoredMessage.Role.ASSISTANT) {
                break;
            }
            if (m.role() == StoredMessage.Role.USER) {
                count++;
            }
        }
        return count;
    }

    private static Long finishedAt(Run run) {
        return run.completedAt() != null ? run.completedAt() : run.failedAt() != null ? run.failedAt() : run.cancelledAt();
    }

    private Tools tools(Run run, List<StoredMessage> messages) {
        int count = 0;
        int failed = 0;
        Set<String> names = new LinkedHashSet<>();
        for (RunStepView step : steps.of(run, messages)) {
            if (step.stepDetails() == null || step.stepDetails().toolCalls() == null) {
                continue;
            }
            for (RunStepView.ToolCall call : step.stepDetails().toolCalls()) {
                count++;
                names.add(call.function().name());
                if (failed(call)) {
                    failed++;
                }
            }
        }
        return new Tools(count, failed, List.copyOf(names));
    }

    /** A flow that ended in error, a system or internal tool that answered an error, or a tool that never ran. */
    static boolean failed(RunStepView.ToolCall call) {
        String output = call.function().output();
        if (call.flowExecution() != null) {
            return "error".equals(call.flowExecution().status());
        }
        if (call.mcp() != null) {
            return call.mcp().errorCode() != null;
        }
        if (output == null) {
            return false;
        }
        if (NOT_RUN.contains(output) || output.startsWith("Unknown tool '")) {
            return true;
        }
        return ("system".equals(call.kind()) || "internal".equals(call.kind())) && output.startsWith("Error: ");
    }
}
