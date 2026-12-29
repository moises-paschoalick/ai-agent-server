package ai.agent.channels;

import ai.agent.channels.WebChatGuard.Caller;
import ai.agent.errors.ApiException;
import ai.agent.errors.ValidationException;
import ai.agent.security.TrustedProxies;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebChatGuardTest {

    private static final String CHROME = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36";
    private final WebChatGuard guard = new WebChatGuard(TrustedProxies.DEFAULT);

    private static Channel channel(List<String> origins, boolean blockBots) {
        return new Channel("chn_w", 1, "Web", 0, null, null, "asst_1", null, "r", "f", true, false, MediaSettings.NONE, true, ChannelType.WEB, null,
                new WebSettings(null, List.of(), false, origins, blockBots, null, null, null));
    }

    private static Caller caller(String origin, String referer, String userAgent) {
        return new Caller("203.0.113.9", origin, referer, userAgent, "chat.example.com");
    }

    @Test
    void withoutSitesOnlyTheChatPageIsLetIn() {
        Channel c = channel(List.of(), false);

        guard.check(c, caller(null, "https://chat.example.com/public/channels/chn_w/chat", CHROME));
        assertThatThrownBy(() -> guard.check(c, caller("https://loja.example", null, CHROME))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> guard.check(c, caller(null, null, null))).isInstanceOf(ApiException.class);
    }

    @Test
    void allowedSitesByOriginOrReferer() {
        Channel c = channel(List.of("https://loja.example", "https://*.marca.example"), false);

        guard.check(c, caller("https://loja.example", null, CHROME));
        guard.check(c, caller(null, "https://loja.example/produtos?id=1", CHROME));
        guard.check(c, caller("https://www.marca.example", null, CHROME));
        guard.check(c, caller(null, "https://chat.example.com/public/channels/chn_w/chat", CHROME)); // its own page
        assertThatThrownBy(() -> guard.check(c, caller("https://marca.example", null, CHROME))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> guard.check(c, caller("http://loja.example", null, CHROME))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> guard.check(c, caller("https://loja.example.evil.com", null, CHROME))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> guard.check(c, caller(null, null, CHROME)))
                .isInstanceOf(ApiException.class).hasMessageContaining("not enabled for this site");
    }

    @Test
    void blockBotsAcceptsOnlyBrowsers() {
        Channel c = channel(List.of(), true);

        guard.check(c, caller("https://chat.example.com", null, CHROME));
        for (String agent : new String[] {null, "", "curl/8.5.0", "python-requests/2.32", "Mozilla/5.0 (compatible; Googlebot/2.1)",
                "Mozilla/5.0 HeadlessChrome/131.0", "Go-http-client/2.0"}) {
            assertThatThrownBy(() -> guard.check(c, caller("https://chat.example.com", null, agent)))
                    .isInstanceOf(ApiException.class).hasMessageContaining("browsers");
        }
    }

    @Test
    void originsAreValidatedAndNormalized() {
        JsonMapper json = JsonMapper.builder().build();

        assertThat(WebChatGuard.origins(json.readTree("[\"HTTPS://Loja.Example/\", \"https://loja.example:443\", \" \", \"https://*.marca.example\"]")))
                .containsExactly("https://loja.example", "https://*.marca.example");
        assertThatThrownBy(() -> WebChatGuard.origins(json.readTree("[\"https://loja.example/chat\"]"))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> WebChatGuard.origins(json.readTree("[\"loja.example\"]"))).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> WebChatGuard.origins(json.readTree("\"https://loja.example\""))).isInstanceOf(ValidationException.class);
    }

    @Test
    void clientIpIsTheFirstHopThatIsNotATrustedProxy() {
        MockHttpServletRequest fromNginx = new MockHttpServletRequest();
        fromNginx.setRemoteAddr("127.0.0.1");
        fromNginx.addHeader("X-Forwarded-For", "6.6.6.6, 198.51.100.7");
        fromNginx.addHeader("X-Forwarded-Host", "chat.example.com");
        assertThat(guard.caller(fromNginx).ip()).isEqualTo("198.51.100.7");
        assertThat(guard.caller(fromNginx).host()).isEqualTo("chat.example.com");

        // Behind Railway's edge too: its address is skipped, and what the client wrote is still not believed
        MockHttpServletRequest behindTwo = new MockHttpServletRequest();
        behindTwo.setRemoteAddr("127.0.0.1");
        behindTwo.addHeader("X-Forwarded-For", "6.6.6.6, 198.51.100.7, 100.64.0.3");
        assertThat(guard.caller(behindTwo).ip()).isEqualTo("198.51.100.7");

        MockHttpServletRequest direct = new MockHttpServletRequest();
        direct.setRemoteAddr("198.51.100.7");
        direct.addHeader("X-Forwarded-For", "6.6.6.6");
        assertThat(guard.caller(direct).ip()).isEqualTo("198.51.100.7");
    }

    @Test
    void privateAddresses() {
        assertThat(WebChatGuard.isPrivate("10.0.0.2")).isTrue();
        assertThat(WebChatGuard.isPrivate("100.64.1.1")).isTrue();
        assertThat(WebChatGuard.isPrivate("fd12::1")).isTrue();
        assertThat(WebChatGuard.isPrivate("::1")).isTrue();
        assertThat(WebChatGuard.isPrivate("8.8.8.8")).isFalse();
        assertThat(WebChatGuard.isPrivate("example.com")).isFalse();
    }
}
