package ai.agent.flows;

import java.time.Clock;
import java.time.Instant;

/** Text for a regex that stops it once the deadline passes, so a slow pattern cannot hold the execution. */
final class DeadlineCharSequence implements CharSequence {

    private final CharSequence text;
    private final Instant deadline;
    private final Clock clock;
    private int reads;

    DeadlineCharSequence(CharSequence text, Instant deadline, Clock clock) {
        this.text = text;
        this.deadline = deadline;
        this.clock = clock;
    }

    @Override
    public char charAt(int index) {
        if (++reads % 10_000 == 0 && !clock.instant().isBefore(deadline)) {
            throw new NodeFailure("The regex passed the time limit of the flow.");
        }
        return text.charAt(index);
    }

    @Override
    public int length() {
        return text.length();
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        return new DeadlineCharSequence(text.subSequence(start, end), deadline, clock);
    }

    @Override
    public String toString() {
        return text.toString();
    }
}
