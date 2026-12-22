package ai.agent.controller;

import ai.agent.errors.ApiException;
import ai.agent.security.PlaygroundLogin;
import ai.agent.security.TrustedProxies;
import org.springframework.beans.factory.annotation.Value;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Login of the playground (FRONTEND_USER and FRONTEND_PASSWORD). Called through the front's proxy, which adds the
 * playground key: POST /playground/login gives the session cookie, GET /playground/session is what nginx asks before
 * each page and /api call, POST /playground/logout ends the session in this browser.
 */
@Slf4j
@RestController
public class PlaygroundLoginController {

    /** Sent by nginx when its login is on: a backend without the credentials then refuses instead of letting all in. */
    static final String LOGIN_REQUIRED_HEADER = "X-Login-Required";

    private final PlaygroundLogin login;
    private final TrustedProxies proxies;

    public PlaygroundLoginController(PlaygroundLogin login,
                                     @Value("${agent.playground.trusted-proxies:" + TrustedProxies.DEFAULT + "}") String trustedProxies) {
        this.login = login;
        this.proxies = new TrustedProxies(trustedProxies);
    }

    public record Credentials(String username, String password) {}

    @GetMapping("/playground/session")
    public ResponseEntity<Map<String, Object>> session(
            @CookieValue(name = PlaygroundLogin.COOKIE, required = false) String token,
            @RequestHeader(name = LOGIN_REQUIRED_HEADER, required = false) String loginRequired) {
        if (!login.enabled()) {
            requireNoFrontLogin(loginRequired);
            return noStore(HttpStatus.OK).body(Map.of("login_required", false));
        }
        if (!login.valid(token)) {
            throw loginRequired();
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("login_required", true);
        body.put("user", login.user());
        return noStore(HttpStatus.OK).body(body);
    }

    @PostMapping("/playground/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody(required = false) Credentials credentials,
                                                     @RequestHeader(name = LOGIN_REQUIRED_HEADER, required = false) String loginRequired,
                                                     HttpServletRequest request) {
        if (!login.enabled()) {
            requireNoFrontLogin(loginRequired);
            return noStore(HttpStatus.OK).body(Map.of("login_required", false));
        }
        String client = proxies.client(request.getHeader("X-Forwarded-For"), request.getRemoteAddr());
        if (login.locked(client)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "invalid_request_error", "too_many_attempts",
                    "Too many wrong attempts. Wait 15 minutes and try again.");
        }
        if (credentials == null || !login.check(client, credentials.username(), credentials.password())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_request_error", "invalid_credentials",
                    "Wrong user or password.");
        }
        ResponseCookie cookie = cookie(login.issue(), Duration.ofDays(7), request);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("login_required", true);
        body.put("user", login.user());
        return noStore(HttpStatus.OK).header(HttpHeaders.SET_COOKIE, cookie.toString()).body(body);
    }

    @PostMapping("/playground/logout")
    public ResponseEntity<Map<String, Object>> logout(HttpServletRequest request) {
        return noStore(HttpStatus.OK).header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO, request).toString())
                .body(Map.of("signed_out", true));
    }

    /** The front asks for a login the backend cannot check: refuse, so nobody gets in without a password. */
    private static void requireNoFrontLogin(String loginRequired) {
        if (loginRequired != null) {
            log.warn("The front asks for a login, but FRONTEND_USER and FRONTEND_PASSWORD are not set on the backend");
            throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_request_error", "login_not_configured",
                    "FRONTEND_USER and FRONTEND_PASSWORD are set on the front but not on the backend: set them on both.");
        }
    }

    private static ApiException loginRequired() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "invalid_request_error", "login_required", "Sign in to the playground.");
    }

    private static ResponseEntity.BodyBuilder noStore(HttpStatus status) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore());
    }

    /** HttpOnly, SameSite=Strict; Secure when the browser came over https (directly or through the platform's proxy). */
    private static ResponseCookie cookie(String value, Duration maxAge, HttpServletRequest request) {
        String proto = request.getHeader("X-Forwarded-Proto");
        boolean https = request.isSecure() || (proto != null && proto.split(",")[0].strip().equalsIgnoreCase("https"));
        return ResponseCookie.from(PlaygroundLogin.COOKIE, value)
                .httpOnly(true).secure(https).sameSite("Strict").path("/").maxAge(maxAge).build();
    }
}
