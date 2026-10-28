package com.agentcore.engine;

import java.util.function.BooleanSupplier;

/**
 * Execution context: run id (null in the sync contract), assistant id (null for the global sync
 * settings), cancellation flag and the tool rounds already spent on the current user input.
 */
public record RunContext(String runId, String assistantId, BooleanSupplier cancelRequested, int initialRounds) {

    public static RunContext sync() {
        return new RunContext(null, null, () -> false, 0);
    }
}
