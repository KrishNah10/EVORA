package com.evora.backend.config;

import com.evora.backend.security.OidcJwtDecoders;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless bearer-token security for the EVORA API.
 * <ul>
 *   <li>Every request needs a valid access token from the OpenID Connect provider (Keycloak) except the health probes and the OpenAPI document
 *       (which is only served by the {@code dev} profile).</li>
 *   <li>No sessions and no cookies, so CSRF protection is unnecessary and disabled; tokens travel only in the
 *       {@code Authorization} header.</li>
 *   <li>Spring Security's default response headers stay on ({@code nosniff}, {@code X-Frame-Options: DENY},
 *       {@code Cache-Control: no-store}, HSTS on HTTPS).</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(EvoraSecurityProperties.class)
public class SecurityConfig {

    private static final String[] PUBLIC_GET = {
        "/api/v1/health",
        "/api/v1/battery-specs",
        "/api/v1/battery-specs/**",
        "/api/v1/stations",
        "/api/v1/stations/**",
        "/actuator/health",
        "/actuator/health/**",
        "/actuator/info",
        "/v3/api-docs",
        "/v3/api-docs/**",
    };

    /**
     * Public read-only routes do not configure {@code oauth2ResourceServer}, so an {@code Authorization}
     * header (even malformed, expired, or belonging to a deleted account) is completely ignored.
     */
    @Bean
    @Order(1)
    SecurityFilterChain publicGetSecurity(HttpSecurity http) throws Exception {
        PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
        List<RequestMatcher> matchers = java.util.Arrays.stream(PUBLIC_GET)
                .<RequestMatcher>map(pattern -> paths.matcher(HttpMethod.GET, pattern))
                .toList();
        http
                .securityMatcher(new OrRequestMatcher(matchers))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll());
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain apiSecurity(HttpSecurity http, JwtDecoder jwtDecoder) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.decoder(jwtDecoder)));
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(EvoraSecurityProperties properties) {
        return OidcJwtDecoders.fromProperties(properties.jwt());
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(EvoraSecurityProperties properties) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        List<String> origins = properties.cors().allowedOrigins();
        if (!origins.isEmpty()) {
            CorsConfiguration api = new CorsConfiguration();
            api.setAllowedOrigins(origins);
            api.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "OPTIONS"));
            api.setAllowedHeaders(List.of("Authorization", "Content-Type"));
            api.setAllowCredentials(false);
            api.setMaxAge(3600L);
            source.registerCorsConfiguration("/api/v1/**", api);
        }
        return source;
    }
}
