package ai.agent.flows;

import java.net.UnknownHostException;

/** The host resolves to an address the server may not call. An UnknownHostException, so the HTTP client stops before connecting. */
public class BlockedDestinationException extends UnknownHostException {

    public BlockedDestinationException(String host, String reason, String allowedHostsVariable) {
        super("Blocked destination: " + host + " is a " + reason + "; only public addresses can be called, unless the host "
                + "is in " + allowedHostsVariable);
    }
}
