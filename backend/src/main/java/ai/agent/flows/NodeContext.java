package ai.agent.flows;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.BooleanSupplier;

/**
 * What a node may use while it runs: the deadline of the execution, its cancellation, the expressions and the
 * secrets of the execution (a node registers each secret it decrypts, so it is masked in what is recorded).
 */
public record NodeContext(String nodeId, Instant deadline, BooleanSupplier cancelled, Expressions expressions, Clock clock,
                          ExecutionSecrets secrets) {

    /** Time left until the deadline; zero when it has passed. */
    public Duration remaining() {
        Duration left = Duration.between(clock.instant(), deadline);
        return left.isNegative() ? Duration.ZERO : left;
    }

    public boolean expired() {
        return !clock.instant().isBefore(deadline);
    }
}
