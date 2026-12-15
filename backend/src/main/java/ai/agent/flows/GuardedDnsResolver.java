package ai.agent.flows;

import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/**
 * Resolves with the system and refuses the whole host when any of its addresses is blocked by {@link AddressGuard}.
 * The client connects to the addresses returned here, so nothing changes between the check and the connection.
 * Hosts of AGENT_FLOWS_ALLOWED_HOSTS pass as they resolve.
 */
public class GuardedDnsResolver implements DnsResolver {

    private final DnsResolver system;
    private final Predicate<String> allowed;

    public GuardedDnsResolver(Predicate<String> allowed) {
        this(SystemDefaultDnsResolver.INSTANCE, allowed);
    }

    GuardedDnsResolver(DnsResolver system, Predicate<String> allowed) {
        this.system = system;
        this.allowed = allowed;
    }

    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        InetAddress[] addresses = system.resolve(host);
        if (!allowed.test(host)) {
            for (InetAddress address : addresses) {
                String reason = AddressGuard.blockedReason(address);
                if (reason != null) {
                    throw new BlockedDestinationException(host, reason + " (" + address.getHostAddress() + ")");
                }
            }
        }
        return addresses;
    }

    @Override
    public List<InetSocketAddress> resolve(String host, int port) throws UnknownHostException {
        return Arrays.stream(resolve(host)).map(a -> new InetSocketAddress(a, port)).toList();
    }

    @Override
    public String resolveCanonicalHostname(String host) throws UnknownHostException {
        return system.resolveCanonicalHostname(host);
    }
}
