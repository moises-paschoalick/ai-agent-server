package ai.agent.flows;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;

/**
 * Addresses a flow may not call: loopback, private (10/8, 172.16/12, 192.168/16, fc00::/7), link-local (169.254/16,
 * with the cloud metadata, and fe80::/10), any-local, multicast, shared (100.64/10), reserved and the IPv4 ones
 * written inside IPv6 (mapped, compatible or NAT64).
 */
public final class AddressGuard {

    private AddressGuard() {
    }

    /** The reason the address is blocked, or null when it may be called. */
    public static String blockedReason(InetAddress address) {
        if (address instanceof Inet6Address v6) {
            byte[] b = v6.getAddress();
            Inet4Address embedded = embeddedV4(b);
            if (embedded != null) {
                String reason = blockedReason(embedded);
                return reason == null ? null : reason + " (inside an IPv6 address)";
            }
            if ((b[0] & 0xfe) == 0xfc) {
                return "private address";
            }
        }
        if (address.isLoopbackAddress()) {
            return "loopback address";
        }
        if (address.isAnyLocalAddress()) {
            return "unspecified address";
        }
        if (address.isLinkLocalAddress()) {
            return "link-local address";
        }
        if (address.isSiteLocalAddress()) {
            return "private address";
        }
        if (address.isMulticastAddress()) {
            return "multicast address";
        }
        if (address instanceof Inet4Address) {
            byte[] b = address.getAddress();
            int first = b[0] & 0xff;
            int second = b[1] & 0xff;
            if (first == 0) {
                return "unspecified address";
            }
            if (first == 100 && second >= 64 && second <= 127) {
                return "shared address space (100.64.0.0/10)";
            }
            if (first == 192 && second == 0 && (b[2] & 0xff) == 0) {
                return "reserved address";
            }
            if (first == 198 && (second == 18 || second == 19)) {
                return "reserved address";
            }
            if (first >= 240) {
                return "reserved address";
            }
        }
        return null;
    }

    /** The IPv4 address in ::ffff:a.b.c.d, ::a.b.c.d or 64:ff9b::a.b.c.d, or null. */
    private static Inet4Address embeddedV4(byte[] b) {
        boolean zeros80 = Arrays.equals(Arrays.copyOfRange(b, 0, 10), new byte[10]);
        boolean mapped = zeros80 && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff;
        boolean compatible = zeros80 && b[10] == 0 && b[11] == 0 && !(b[12] == 0 && b[13] == 0 && b[14] == 0 && (b[15] == 0 || b[15] == 1));
        boolean nat64 = (b[0] & 0xff) == 0x00 && (b[1] & 0xff) == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b
                && Arrays.equals(Arrays.copyOfRange(b, 4, 12), new byte[8]);
        if (!mapped && !compatible && !nat64) {
            return null;
        }
        try {
            return (Inet4Address) InetAddress.getByAddress(Arrays.copyOfRange(b, 12, 16));
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
