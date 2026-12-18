package ai.agent.flows;

/** A node failed: the message goes to {@code msg.error} or, without an error port, to the tool result. */
public class NodeFailure extends RuntimeException {

    public NodeFailure(String message) {
        super(message);
    }

    public NodeFailure(String message, Throwable cause) {
        super(message, cause);
    }
}
