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
 * Every route needs {@code Authorization: Bearer <key>} except GET /health, CORS preflight and the web chat
 * ({@code /public/**}: static widget and the visitors' API, which has its own token), open to any origin.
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
                        .requestMatchers("/public/**").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint(new ApiKeyAuthenticationEntryPoint()))
                .addFilterBefore(new ApiKeyAuthFilter(keys), AnonymousAuthenticationFilter.class);
        return http.build();
    }

    /**
     * CORS. {@code /public/**} (the web chat, embedded in other sites) accepts any origin, without credentials: the
     * visitor token goes in a header. The rest accepts the origins listed (patterns such as {@code http://localhost:*}
     * work too); the key still travels in {@code Authorization}, so no credentials either. Empty list: no CORS headers
     * outside /public, and browsers on other origins are refused.
     */
    static UrlBasedCorsConfigurationSource corsSource(List<String> origins) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // Registered first: the first pattern that matches wins
        CorsConfiguration chat = new CorsConfiguration();
        chat.addAllowedOriginPattern("*");
        chat.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        chat.setAllowedHeaders(List.of("Content-Type", "X-Visitor-Token"));
        chat.setExposedHeaders(List.of("Retry-After"));
        chat.setAllowCredentials(false);
        chat.setMaxAge(Duration.ofHours(1));
        source.registerCorsConfiguration("/public/**", chat);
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
