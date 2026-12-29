package org.foraf.srvc.infrastructure.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.DispatcherType;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Stateless JWT resource-server security. Roles come from the MS-Auth {@code role} claim and are exposed as
 * {@code ROLE_ADMIN}, {@code ROLE_OPHTHALMOLOGIST}, {@code ROLE_RECEPTIONIST}, and
 * {@code ROLE_INTERNAL_SERVICE} authorities. MS-Auth issues the administrator role as {@code ADMINISTRATOR}, which is exposed as
 * {@code ROLE_ADMIN}. Requests without a token are {@code PUBLIC}: they may read the catalog but never mutate it.
 */
@Configuration
public class SecurityConfig {

    private static final String API_PATH = "/api/v1/**";
    private static final String COMPATIBILITY_PATH = "/api/v1/services/*/specialists";
    private static final String PRICE_PATH = "/api/v1/catalog/price";
    private static final String PRICE_STREAM_PATH = "/api/v1/catalog/price/stream";
    private static final String SERVICES_STREAM_PATH = "/api/v1/services/stream";
    private static final String INTERNAL_PATH = "/internal/v1/**";
    private static final String INTERNAL_SERVICE_PATH = "/internal/v1/services/*";
    private static final String INTERNAL_SPECIALISTS_PATH = "/internal/v1/services/*/specialists";
    private static final String INTERNAL_PRICE_PATH = "/internal/v1/price";
    private static final String AUTH_ADMINISTRATOR_ROLE = "ADMINISTRATOR";
    private static final Set<String> ROLES = Set.of("ADMIN", "OPHTHALMOLOGIST", "RECEPTIONIST", "INTERNAL_SERVICE");

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, BearerTokenResolver bearerTokenResolver,
                                            JwtAuthenticationConverter jwtAuthenticationConverter,
                                            ObjectMapper objectMapper) throws Exception {
        ProblemDetailSecurityHandler errorHandler = new ProblemDetailSecurityHandler(objectMapper);
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        // The re-dispatch that completes an SSE connection belongs to a request already authorized.
                        .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health/**", "/actuator/prometheus").permitAll()
                        .requestMatchers(PRICE_PATH).hasAnyRole("ADMIN", "RECEPTIONIST")
                        // The stream also announces service changes, which the ophthalmologist profile follows.
                        .requestMatchers(PRICE_STREAM_PATH).hasAnyRole("ADMIN", "RECEPTIONIST", "OPHTHALMOLOGIST")
                        .requestMatchers(HttpMethod.GET, COMPATIBILITY_PATH)
                        .hasRole("ADMIN")
                        // Patients follow it too while they book.
                        .requestMatchers(SERVICES_STREAM_PATH).authenticated()
                        .requestMatchers(HttpMethod.GET, API_PATH).permitAll()
                        // Other services authenticate with a shared secret, checked by the controller.
                        .requestMatchers(HttpMethod.GET, INTERNAL_SERVICE_PATH, INTERNAL_SPECIALISTS_PATH,
                                INTERNAL_PRICE_PATH).permitAll()
                        .requestMatchers(INTERNAL_PATH).hasRole("INTERNAL_SERVICE")
                        .requestMatchers(API_PATH).hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler)
                        .bearerTokenResolver(bearerTokenResolver)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)));
        return http.build();
    }

    /** Reads the token from the {@code Authorization} header, or from the session cookie when absent. */
    @Bean
    BearerTokenResolver bearerTokenResolver(@Value("${srvc.jwt.cookie-name}") String cookieName) {
        DefaultBearerTokenResolver headerResolver = new DefaultBearerTokenResolver();
        return request -> {
            String token = headerResolver.resolve(request);
            if (token != null || request.getCookies() == null) {
                return token;
            }
            for (Cookie cookie : request.getCookies()) {
                if (cookieName.equals(cookie.getName()) && !cookie.getValue().isBlank()) {
                    return cookie.getValue();
                }
            }
            return null;
        };
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::authorities);
        return converter;
    }

    private static List<GrantedAuthority> authorities(Jwt jwt) {
        String claim = jwt.getClaimAsString("role");
        String role = AUTH_ADMINISTRATOR_ROLE.equals(claim) ? "ADMIN" : claim;
        if (role == null || !ROLES.contains(role)) {
            return List.of();
        }
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
