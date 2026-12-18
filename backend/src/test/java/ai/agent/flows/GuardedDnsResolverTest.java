package ai.agent.flows;

import org.apache.hc.client5.http.DnsResolver;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GuardedDnsResolverTest {

    /** Resolves each name to the given addresses, without DNS. */
    private record FakeDns(Map<String, String[]> names) implements DnsResolver {
        @Override
        public InetAddress[] resolve(String host) throws UnknownHostException {
            String[] ips = names.get(host);
            if (ips == null) {
                throw new UnknownHostException(host);
            }
            InetAddress[] out = new InetAddress[ips.length];
            for (int i = 0; i < ips.length; i++) {
                out[i] = InetAddress.getByName(ips[i]);
            }
            return out;
        }

        @Override
        public String resolveCanonicalHostname(String host) {
            return host;
        }
    }

    private static String reason(String ip) throws Exception {
        return AddressGuard.blockedReason(InetAddress.getByName(ip));
    }

    @Test
    void internalAddressesAreBlocked() throws Exception {
        for (String ip : new String[]{"127.0.0.1", "127.8.9.10", "10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.1",
                "169.254.169.254", "100.64.0.1", "100.127.255.254", "0.0.0.0", "224.0.0.1", "::1", "::", "fc00::1", "fd12:3456::1",
                "fe80::1", "::ffff:127.0.0.1", "::ffff:169.254.169.254", "64:ff9b::a00:1", "240.0.0.1"}) {
            assertThat(reason(ip)).as(ip).isNotNull();
        }
    }

    @Test
    void publicAddressesPass() throws Exception {
        for (String ip : new String[]{"8.8.8.8", "1.1.1.1", "172.32.0.1", "100.128.0.1", "2606:4700:4700::1111", "::ffff:8.8.8.8"}) {
            assertThat(reason(ip)).as(ip).isNull();
        }
    }

    @Test
    void oneInternalAddressBlocksTheWholeHost() {
        GuardedDnsResolver resolver = new GuardedDnsResolver(new FakeDns(Map.of(
                "public.test", new String[]{"8.8.8.8"},
                "mixed.test", new String[]{"8.8.8.8", "10.0.0.7"},
                "metadata.test", new String[]{"169.254.169.254"})), host -> false);
        assertThatCode(() -> resolver.resolve("public.test")).doesNotThrowAnyException();
        assertThatThrownBy(() -> resolver.resolve("mixed.test")).isInstanceOf(BlockedDestinationException.class)
                .hasMessageContaining("Blocked destination").hasMessageContaining("10.0.0.7");
        assertThatThrownBy(() -> resolver.resolve("metadata.test", 80)).isInstanceOf(BlockedDestinationException.class)
                .hasMessageContaining("link-local");
    }

    @Test
    void allowedHostsPassAsTheyResolve() throws Exception {
        GuardedDnsResolver resolver = new GuardedDnsResolver(new FakeDns(Map.of("api-loja", new String[]{"10.0.0.5"})),
                host -> host.equals("api-loja"));
        assertThat(resolver.resolve("api-loja")).extracting(InetAddress::getHostAddress).containsExactly("10.0.0.5");
    }
}
