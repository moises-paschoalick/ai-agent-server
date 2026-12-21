package ai.agent.engine;

import ai.agent.llm.CancelSignal;

/**
 * Execution context: run id (null in a thread paused before playground runs existed), assistant id (null for the
 * global sync settings), the signal that stops the execution and the tool rounds already spent on the current user
 * input. With a {@code listener}, the text of the model goes to it as it arrives.
 */
public record RunContext(String runId, String assistantId, CancelSignal cancel, int initialRounds, StreamListener listener) {

    /** Nobody reads the text before the end. */
    public RunContext(String runId, String assistantId, CancelSignal cancel, int initialRounds) {
        this(runId, assistantId, cancel, initialRounds, null);
    }

    public static RunContext sync() {
        return new RunContext(null, null, new CancelSignal(), 0);
    }

    public boolean cancelled() {
        return cancel.isCancelled();
    }
}
