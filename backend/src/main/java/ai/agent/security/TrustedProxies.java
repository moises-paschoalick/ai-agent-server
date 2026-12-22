package ai.agent.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;

/**
 * The proxies whose X-Forwarded-For entries can be believed, as CIDR ranges. Reading the header from the right, the
 * first hop outside these ranges is the client: whatever is to its left was written by the client itself. A private
 * address is not skipped on its own, since on a company network the clients themselves have private addresses.
 */
public final class TrustedProxies {

    /** Loopback, and 100.64.0.0/10, where platform edges such as Railway's forward from. */
    public static final String DEFAULT = "127.0.0.0/8,::1/128,100.64.0.0/10";

    private record Range(byte[] network, int bits) {
        boolean contains(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int full = bits / 8;
            for (int i = 0; i < full; i++) {
                if (address[i] != network[i]) {
                    return false;
                }
            }
            int rest = bits % 8;
            if (rest == 0) {
                return true;
            }
            int mask = 0xff << (8 - rest) & 0xff;
            return (address[full] & mask) == (network[full] & mask);
        }
    }

    private final List<Range> ranges;

    public TrustedProxies(String cidrs) {
        this.ranges = Arrays.stream(cidrs == null ? new String[0] : cidrs.split(","))
                .map(String::strip).filter(s -> !s.isEmpty()).map(TrustedProxies::parse).toList();
    }

    /** The client of the request: see the class comment. */
    public String client(String forwardedFor, String remoteAddr) {
        if (forwardedFor == null || forwardedFor.isBlank()) {
            return remoteAddr;
        }
        String[] hops = forwardedFor.split(",");
        String leftmost = remoteAddr;
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = hops[i].strip();
            if (hop.isEmpty()) {
                continue;
            }
            if (!trusted(hop)) {
                return hop;
            }
            leftmost = hop;
        }
        return leftmost; // every hop is a trusted proxy: the request started at one of them
    }

    boolean trusted(String address) {
        byte[] bytes = literal(address);
        return bytes != null && ranges.stream().anyMatch(r -> r.contains(bytes));
    }

    private static Range parse(String cidr) {
        int slash = cidr.indexOf('/');
        byte[] network = literal(slash < 0 ? cidr : cidr.substring(0, slash));
        if (network == null) {
            throw new IllegalArgumentException("Not an IP range: '" + cidr + "' (use e.g. 10.0.0.0/8)");
        }
        int bits = slash < 0 ? network.length * 8 : Integer.parseInt(cidr.substring(slash + 1));
        if (bits < 0 || bits > network.length * 8) {
            throw new IllegalArgumentException("Bad prefix length in '" + cidr + "'");
        }
        return new Range(network, bits);
    }

    /** The bytes of an IP literal; null for anything else, never a DNS lookup. */
    private static byte[] literal(String address) {
        if (!address.matches("[0-9a-fA-F:.]+") || !(address.contains(".") || address.contains(":"))) {
            return null;
        }
        try {
            return InetAddress.getByName(address).getAddress();
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
