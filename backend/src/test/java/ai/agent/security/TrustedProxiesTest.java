package ai.agent.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TrustedProxiesTest {

    private final TrustedProxies defaults = new TrustedProxies(TrustedProxies.DEFAULT);

    @Test
    void withoutTheHeaderItIsTheConnection() {
        assertThat(defaults.client(null, "172.18.0.3")).isEqualTo("172.18.0.3");
        assertThat(defaults.client(" ", "172.18.0.3")).isEqualTo("172.18.0.3");
    }

    @Test
    void aClientOnAPrivateNetworkCannotPickAnotherAddress() {
        // the client wrote 203.0.113.7; our nginx appended the address it really came from
        assertThat(defaults.client("203.0.113.7, 10.0.0.5", "172.18.0.2")).isEqualTo("10.0.0.5");
        assertThat(defaults.client("anything, 192.168.1.20", "172.18.0.2")).isEqualTo("192.168.1.20");
    }

    @Test
    void thePlatformEdgeIsSkipped() {
        // Railway: its edge (100.64/10) appends the visitor, our nginx appends the edge
        assertThat(defaults.client("1.1.1.1, 203.0.113.9, 100.64.0.5", "10.250.0.4")).isEqualTo("203.0.113.9");
        assertThat(defaults.client("198.51.100.4, 127.0.0.1", "127.0.0.1")).isEqualTo("198.51.100.4");
    }

    @Test
    void onlyTrustedProxiesMeansTheRequestStartedThere() {
        assertThat(defaults.client("127.0.0.1", "127.0.0.1")).isEqualTo("127.0.0.1");
        assertThat(defaults.client("100.64.0.9, 127.0.0.1", "127.0.0.1")).isEqualTo("100.64.0.9");
    }

    @Test
    void aCompanyProxyIsTrustedWhenListed() {
        TrustedProxies company = new TrustedProxies(TrustedProxies.DEFAULT + ",10.0.0.2/32");
        assertThat(company.client("10.0.0.77, 10.0.0.2", "172.18.0.2")).isEqualTo("10.0.0.77");
        assertThat(defaults.client("10.0.0.77, 10.0.0.2", "172.18.0.2")).isEqualTo("10.0.0.2");
    }

    @Test
    void rangesWorkForIpv6AndOddPrefixes() {
        TrustedProxies p = new TrustedProxies("fd00::/8, 10.1.128.0/17");
        assertThat(p.trusted("fd12::1")).isTrue();
        assertThat(p.trusted("fe80::1")).isFalse();
        assertThat(p.trusted("10.1.200.1")).isTrue();
        assertThat(p.trusted("10.1.127.255")).isFalse();
        assertThat(p.trusted("not-an-address")).isFalse();
    }

    @Test
    void aBadRangeStopsTheStartWithItsName() {
        assertThatThrownBy(() -> new TrustedProxies("10.0.0.0/8, office"))
                .hasMessageContaining("'office'");
        assertThatThrownBy(() -> new TrustedProxies("10.0.0.0/40")).hasMessageContaining("10.0.0.0/40");
    }
}
