package ai.agent.flows;

import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.apache.hc.core5.net.InetAddressUtils;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/**
 * Resolves with the system and refuses the whole host when any of its addresses is blocked by {@link AddressGuard}.
 * The client connects to the addresses returned here, so nothing changes between the check and the connection.
 * The allowed hosts pass as they resolve; {@code variable} is the one that lists them, named in the errors.
 */
public class GuardedDnsResolver implements DnsResolver {

    private final DnsResolver system;
    private final Predicate<String> allowed;
    private final String variable;

    /** For the flows. */
    public GuardedDnsResolver(Predicate<String> allowed) {
        this(SystemDefaultDnsResolver.INSTANCE, allowed);
    }

    GuardedDnsResolver(DnsResolver system, Predicate<String> allowed) {
        this(system, allowed, FlowSettings.ALLOWED_HOSTS);
    }

    public GuardedDnsResolver(DnsResolver system, Predicate<String> allowed, String variable) {
        this.system = system;
        this.allowed = allowed;
        this.variable = variable;
    }

    /**
     * An IP written in the URL ({@code host}, with or without brackets): the client does not ask the resolver for it,
     * so it is checked before the request.
     */
    public static void checkLiteral(String host, Predicate<String> allowed, String variable) throws UnknownHostException {
        String bare = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        if (allowed.test(bare) || !(InetAddressUtils.isIPv4(bare) || InetAddressUtils.isIPv6(bare))) {
            return;
        }
        String reason = AddressGuard.blockedReason(InetAddress.getByName(bare));
        if (reason != null) {
            throw new BlockedDestinationException(bare, reason, variable);
        }
    }

    @Override
    public InetAddress[] resolve(String host) throws UnknownHostException {
        InetAddress[] addresses = system.resolve(host);
        if (!allowed.test(host)) {
            for (InetAddress address : addresses) {
                String reason = AddressGuard.blockedReason(address);
                if (reason != null) {
                    throw new BlockedDestinationException(host, reason + " (" + address.getHostAddress() + ")", variable);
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
