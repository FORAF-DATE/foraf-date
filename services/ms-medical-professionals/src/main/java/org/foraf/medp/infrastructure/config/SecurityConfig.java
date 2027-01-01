package org.foraf.medp.infrastructure.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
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
 * Stateless JWT resource-server security. Roles come from the MS-Auth {@code role} claim and are exposed
 * as {@code ROLE_ADMIN} and {@code ROLE_OPHTHALMOLOGIST} authorities. MS-Auth issues the
 * administrator role as {@code ADMINISTRATOR}, which is exposed as {@code ROLE_ADMIN}.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final String SPECIALISTS_BASE = "/api/v1/medical-professionals/specialists";
    private static final String SPECIALISTS_PATH = SPECIALISTS_BASE + "/**";
    private static final String AUTH_ADMINISTRATOR_ROLE = "ADMINISTRATOR";
    private static final Set<String> ROLES = Set.of("ADMIN", "OPHTHALMOLOGIST", "RECEPTIONIST");

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, BearerTokenResolver bearerTokenResolver,
                                            JwtAuthenticationConverter jwtAuthenticationConverter,
                                            ObjectMapper objectMapper)
            throws Exception {
        ProblemDetailSecurityHandler errorHandler = new ProblemDetailSecurityHandler(objectMapper);
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        // The re-dispatch that completes an SSE connection belongs to a request already authorized.
                        .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health/**").permitAll()
                        // Other services authenticate with a shared secret, checked by the controller.
                        .requestMatchers(HttpMethod.GET, "/internal/v1/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/medical-professionals/clinic-hours")
                                .hasAnyRole("ADMIN", "OPHTHALMOLOGIST", "RECEPTIONIST")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/medical-professionals/clinic-hours")
                                .hasRole("ADMIN")
                        // Ownership (an ophthalmologist only reads their own agenda) is checked in the handlers.
                        .requestMatchers(HttpMethod.GET, SPECIALISTS_BASE + "/*/schedules", SPECIALISTS_BASE + "/*/blocks")
                                .hasAnyRole("ADMIN", "OPHTHALMOLOGIST")
                        .requestMatchers(HttpMethod.GET, SPECIALISTS_PATH)
                                .hasAnyRole("ADMIN", "OPHTHALMOLOGIST")
                        .requestMatchers(HttpMethod.PUT, SPECIALISTS_BASE + "/*/schedules")
                                .hasAnyRole("ADMIN", "OPHTHALMOLOGIST")
                        .requestMatchers(HttpMethod.POST, SPECIALISTS_BASE + "/*/blocks")
                                .hasAnyRole("ADMIN", "OPHTHALMOLOGIST")
                        .requestMatchers(HttpMethod.DELETE, SPECIALISTS_BASE + "/*/blocks/*")
                                .hasAnyRole("ADMIN", "OPHTHALMOLOGIST")
                        .requestMatchers(HttpMethod.GET, "/api/v1/medical-professionals/specialty-services")
                                .hasAnyRole("ADMIN", "OPHTHALMOLOGIST")
                        // Ownership of the profile is checked in the command handler.
                        .requestMatchers(HttpMethod.POST, SPECIALISTS_BASE)
                                .hasAnyRole("ADMIN", "OPHTHALMOLOGIST")
                        .requestMatchers(HttpMethod.PUT, SPECIALISTS_BASE + "/*")
                                .hasAnyRole("ADMIN", "OPHTHALMOLOGIST")
                        .requestMatchers(SPECIALISTS_PATH).hasRole("ADMIN")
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
    BearerTokenResolver bearerTokenResolver(@Value("${medp.jwt.cookie-name}") String cookieName) {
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
