package ai.agent.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.time.Duration;
import java.util.List;

/**
 * Every route needs {@code Authorization: Bearer <key>} except GET /health, CORS preflight, the webhook of the WhatsApp
 * channels, protected by the signature of Meta, and the web chat ({@code /public/channels}, whose visitors have their
 * own token, and its widget).
 * Stateless: no session, no CSRF, no basic/form login, no generated password.
 * Browsers on the origins in {@code agent.cors.allowed-origins} may call the API (CORS); none by default.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, ApiKeys keys,
                                                   @Value("${agent.cors.allowed-origins:}") List<String> corsOrigins) throws Exception {
        http
                .cors(c -> c.configurationSource(corsSource(corsOrigins)))
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/health").permitAll()
                        .requestMatchers("/error").permitAll()
                        // Called by Meta, without a key: each notification is checked by its signature
                        .requestMatchers("/public/whatsapp/**").permitAll()
                        // The web chat: WebChatGuard checks the site and the visitor's token stands for the key
                        .requestMatchers("/public/channels/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/public/web-chat.js").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint(new ApiKeyAuthenticationEntryPoint()))
                .addFilterBefore(new ApiKeyAuthFilter(keys), AnonymousAuthenticationFilter.class);
        return http.build();
    }

    /**
     * CORS. {@code /public/channels/**} (the web chat, embedded in other sites) accepts any origin, without credentials:
     * the visitor token goes in a header and WebChatGuard refuses the sites that the channel does not allow. The rest accepts the origins listed (patterns such as {@code http://localhost:*}
     * work too); the key still travels in {@code Authorization}, so no credentials either. Empty list: no CORS headers
     * outside the web chat, and browsers on other origins are refused.
     */
    static UrlBasedCorsConfigurationSource corsSource(List<String> origins) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // Registered first: the first pattern that matches wins
        CorsConfiguration chat = new CorsConfiguration();
        chat.addAllowedOrigin("*");
        chat.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        chat.setAllowedHeaders(List.of("Content-Type", "X-Visitor-Token"));
        chat.setExposedHeaders(List.of("Retry-After", "X-Visitor-Token"));
        chat.setAllowCredentials(false);
        chat.setMaxAge(Duration.ofHours(1));
        source.registerCorsConfiguration("/public/channels/**", chat);
        List<String> allowed = origins.stream().map(String::strip).filter(o -> !o.isEmpty()).toList();
        if (allowed.isEmpty()) {
            return source;
        }
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOriginPatterns(allowed);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("*"));
        cors.setAllowCredentials(false);
        cors.setMaxAge(Duration.ofHours(1));
        source.registerCorsConfiguration("/**", cors);
        return source;
    }

    /** No users: keeps Spring Boot from generating a password. */
    @Bean
    public UserDetailsService userDetailsService() {
        return new InMemoryUserDetailsManager();
    }
}
