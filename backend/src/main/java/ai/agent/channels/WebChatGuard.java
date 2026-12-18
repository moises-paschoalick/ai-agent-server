package ai.agent.channels;

import ai.agent.errors.ApiException;
import ai.agent.errors.ValidationException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Who calls the web chat, and whether the channel lets it in. Origin, Referer and User-Agent are sent by browsers and
 * cannot be changed by a page's script, so they keep other sites from embedding the chat; a script outside a browser
 * can send anything, which is what the rate limits ({@link WebChatLimiter}) are for.
 */
@Component
public class WebChatGuard {

    /** Who called: the client's IP and the headers the checks read. {@code host}: the address the client used. */
    public record Caller(String ip, String origin, String referer, String userAgent, String host) {}

    private static final Pattern ORIGIN = Pattern.compile("https?://(\\*\\.)?[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*(:\\d{1,5})?");
    /** Tools and crawlers; browsers (including in-app ones) never send these. */
    private static final Pattern NOT_A_BROWSER = Pattern.compile(
            "curl|wget|httpie|python|aiohttp|httpx|go-http-client|java/|okhttp|apache-httpclient|libwww|node-fetch|axios|undici"
                    + "|postman|insomnia|scrapy|headlesschrome|phantomjs|puppeteer|playwright|selenium|bot\\b|bot/|crawler|spider|slurp",
            Pattern.CASE_INSENSITIVE);

    private final int proxyHops;

    public WebChatGuard(@Value("${agent.web-chat.proxy-hops:1}") int proxyHops) {
        this.proxyHops = Math.max(0, proxyHops);
    }

    /**
     * X-Forwarded-For is read only from a proxy (a private or loopback address): each of the {@code proxyHops} proxies
     * appends who called it, so the client is that many entries from the end; entries before it may be made up.
     */
    public Caller caller(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        boolean fromProxy = isPrivate(remote);
        String ip = remote;
        String host = request.getHeader("Host");
        if (fromProxy && proxyHops > 0) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String[] hops = forwarded.split(",");
                String client = hops[Math.max(0, hops.length - proxyHops)].strip();
                if (!client.isEmpty()) {
                    ip = client;
                }
            }
            String forwardedHost = request.getHeader("X-Forwarded-Host");
            if (forwardedHost != null && !forwardedHost.isBlank()) {
                host = forwardedHost.split(",")[0].strip();
            }
        }
        return new Caller(ip, request.getHeader("Origin"), request.getHeader("Referer"), request.getHeader("User-Agent"), host);
    }

    /** 403 when the channel does not take requests from this site or from this kind of client. */
    public void check(Channel channel, Caller caller) {
        WebSettings web = channel.web();
        if (web.blockBots() && !looksLikeBrowser(caller.userAgent())) {
            throw forbidden("This chat only answers browsers.");
        }
        if (!web.allowedOrigins().isEmpty() && !allowedSite(web.allowedOrigins(), caller)) {
            throw forbidden("This chat is not enabled for this site.");
        }
    }

    static boolean looksLikeBrowser(String userAgent) {
        return userAgent != null && userAgent.startsWith("Mozilla/") && !NOT_A_BROWSER.matcher(userAgent).find();
    }

    /** The site in Origin, or in Referer when the browser sends no Origin (same-site GET); the chat's own page always passes. */
    static boolean allowedSite(List<String> allowed, Caller caller) {
        String site = site(caller.origin());
        if (site == null) {
            site = site(caller.referer());
        }
        if (site == null) {
            return false;
        }
        String siteHost = URI.create(site).getAuthority();
        if (caller.host() != null && siteHost.equalsIgnoreCase(caller.host())) {
            return true;
        }
        for (String rule : allowed) {
            if (matches(rule, site)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matches(String rule, String site) {
        if (!rule.contains("*.")) {
            return rule.equals(site);
        }
        String scheme = rule.substring(0, rule.indexOf("://") + 3);
        String suffix = rule.substring(rule.indexOf("*.") + 1); // ".site.com[:port]"
        return site.startsWith(scheme) && site.endsWith(suffix) && site.length() > scheme.length() + suffix.length();
    }

    /** scheme://host[:port] in lowercase, without the default port; null when it is not an http(s) address. */
    static String site(String url) {
        if (url == null || url.isBlank() || url.equals("null")) {
            return null;
        }
        try {
            URI uri = URI.create(url.strip());
            String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme) || uri.getHost() == null) {
                return null;
            }
            int port = uri.getPort();
            boolean defaultPort = port == -1 || ("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443);
            return scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT) + (defaultPort ? "" : ":" + port);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Validates and normalizes {@code allowed_origins}: a list of scheme://host[:port], with an optional *. before the host. */
    static List<String> origins(JsonNode value) {
        if (value == null || value.isNull()) {
            return List.of();
        }
        if (!value.isArray()) {
            throw new ValidationException("allowed_origins must be a list of addresses such as https://site.com", "allowed_origins");
        }
        List<String> origins = new ArrayList<>();
        for (JsonNode item : value) {
            if (!item.isString()) {
                throw new ValidationException("allowed_origins must be a list of addresses such as https://site.com", "allowed_origins");
            }
            String origin = item.asString().strip().toLowerCase(Locale.ROOT);
            while (origin.endsWith("/")) {
                origin = origin.substring(0, origin.length() - 1);
            }
            if (origin.isEmpty()) {
                continue;
            }
            if (!ORIGIN.matcher(origin).matches()) {
                throw new ValidationException("'" + item.asString().strip() + "' is not an origin: use scheme and host only, such as "
                        + "https://site.com or https://*.site.com (no path)", "allowed_origins");
            }
            String normalized = origin.replaceFirst("^https://([^/]+):443$", "https://$1").replaceFirst("^http://([^/]+):80$", "http://$1");
            if (!origins.contains(normalized)) {
                origins.add(normalized);
            }
        }
        if (origins.size() > WebSettings.MAX_ORIGINS) {
            throw new ValidationException("allowed_origins must have at most " + WebSettings.MAX_ORIGINS + " items", "allowed_origins");
        }
        return origins;
    }

    private static final Pattern IP_LITERAL = Pattern.compile("[0-9a-fA-F:.]+");

    /** Loopback, private, link-local, carrier-grade NAT (100.64/10) or unique local IPv6: where a proxy of ours would be. */
    static boolean isPrivate(String address) {
        if (address == null || !IP_LITERAL.matcher(address).matches()) {
            return false;
        }
        try {
            InetAddress ip = InetAddress.getByName(address); // a literal: no DNS lookup
            byte[] bytes = ip.getAddress();
            boolean cgnat = bytes.length == 4 && (bytes[0] & 0xff) == 100 && (bytes[1] & 0xc0) == 64;
            boolean uniqueLocal = bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
            return ip.isLoopbackAddress() || ip.isSiteLocalAddress() || ip.isLinkLocalAddress() || cgnat || uniqueLocal;
        } catch (UnknownHostException e) {
            return false;
        }
    }

    private static ApiException forbidden(String message) {
        return new ApiException(HttpStatus.FORBIDDEN, "invalid_request_error", "web_chat_forbidden", message);
    }
}
