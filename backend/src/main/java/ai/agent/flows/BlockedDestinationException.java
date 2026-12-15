package ai.agent.flows;

import java.net.UnknownHostException;

/** The host resolves to an address flows may not call. An UnknownHostException, so the HTTP client stops before connecting. */
public class BlockedDestinationException extends UnknownHostException {

    public BlockedDestinationException(String host, String reason) {
        super("Blocked destination: " + host + " is a " + reason + "; only public addresses can be called, unless the host "
                + "is in AGENT_FLOWS_ALLOWED_HOSTS");
    }
}
