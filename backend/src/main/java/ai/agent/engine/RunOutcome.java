package ai.agent.engine;

import ai.agent.memory.MessageImage;
import ai.agent.memory.ToolCall;
import dev.langchain4j.model.output.TokenUsage;

import java.math.BigDecimal;
import java.util.List;

/**
 * How an execution ended. {@code usage} is the sum over every model call of the execution.
 */
public sealed interface RunOutcome {

    TokenUsage usage();

    /** The model answered with text; {@code model} is the name reported by the provider. */
    /** {@code images}: the generated images attached to the recorded answer (empty when none). */
    /** {@code costUsd}: the sum over the model calls of the turn, null when one of them had no known price. */
    record MessageOutcome(String text, TokenUsage usage, int rounds, String model, List<MessageImage> images,
                          BigDecimal costUsd) implements RunOutcome {

        public MessageOutcome {
            images = images == null ? List.of() : List.copyOf(images);
        }

        public MessageOutcome(String text, TokenUsage usage, int rounds, String model, List<MessageImage> images) {
            this(text, usage, rounds, model, images, null);
        }

        public MessageOutcome(String text, TokenUsage usage, int rounds, String model) {
            this(text, usage, rounds, model, List.of());
        }
    }

    /** The model asked for client (dynamic) tools; system tools of the same turn were already executed. */
    record ToolCallsOutcome(List<ToolCall> pending, TokenUsage usage, int rounds) implements RunOutcome {}

    /** Stopped before an answer, e.g. reason "max_tool_rounds"; {@code text} is the recorded notice. */
    record IncompleteOutcome(String reason, String text, TokenUsage usage, int rounds, String model, BigDecimal costUsd)
            implements RunOutcome {

        public IncompleteOutcome(String reason, String text, TokenUsage usage, int rounds, String model) {
            this(reason, text, usage, rounds, model, null);
        }
    }

    /** The model call failed; code is rate_limit_exceeded, timeout or server_error. */
    record FailedOutcome(String code, String message, TokenUsage usage) implements RunOutcome {}

    /** Cancellation was requested; a response that arrived afterwards was discarded. */
    record CancelledOutcome(TokenUsage usage) implements RunOutcome {}
}
