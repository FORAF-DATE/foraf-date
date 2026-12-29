package org.foraf.pay.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.Cookie;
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
 * Stateless JWT resource-server security. The MS-Auth {@code role} claim is exposed as a {@code ROLE_} authority;
 * the {@code ADMINISTRATOR} role is exposed as {@code ROLE_ADMIN}.
 */
@Configuration
public class SecurityConfig {

    private static final String API = "/api/v1/payments";
    private static final String[] CASH_DESK = {"RECEPTIONIST", "ADMIN"};
    private static final String AUTH_ADMINISTRATOR_ROLE = "ADMINISTRATOR";
    private static final Set<String> ROLES = Set.of("ADMIN", "RECEPTIONIST", "OPHTHALMOLOGIST", "PATIENT");

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, BearerTokenResolver bearerTokenResolver,
                                            JwtAuthenticationConverter jwtAuthenticationConverter,
                                            ObjectMapper objectMapper) throws Exception {
        ProblemDetailSecurityHandler errorHandler = new ProblemDetailSecurityHandler(objectMapper);
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        // Errors are rendered in a second dispatch of a request already decided.
                        .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health/**").permitAll()
                        // The gateway proves itself with a signature; a receipt check shows no personal data.
                        .requestMatchers(HttpMethod.POST, API + "/webhooks/stripe").permitAll()
                        .requestMatchers(HttpMethod.GET, API + "/receipts/verify/*").permitAll()
                        .requestMatchers(HttpMethod.POST, API + "/intents", API + "/intents/*/cancel").hasRole("PATIENT")
                        .requestMatchers(HttpMethod.GET, API + "/me").hasRole("PATIENT")
                        // An ophthalmologist sees the payment status in the appointment views of MS-Appointments.
                        .requestMatchers(HttpMethod.GET, API + "/appointments/*")
                            .hasAnyRole("PATIENT", "RECEPTIONIST", "ADMIN")
                        .requestMatchers(HttpMethod.GET, API + "/*/receipt", API + "/*/receipt.pdf")
                            .hasAnyRole("PATIENT", "RECEPTIONIST", "ADMIN")
                        .requestMatchers(HttpMethod.POST, API + "/*/refunds/authorization").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, API + "/refunds/pending-authorization").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, API + "/counter", API + "/*/refunds/delivery")
                            .hasAnyRole(CASH_DESK)
                        .requestMatchers(HttpMethod.GET, API + "/refunds/lookup", API + "/movements",
                                API + "/movements/daily-closing").hasAnyRole(CASH_DESK)
                        .anyRequest().denyAll())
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
    BearerTokenResolver bearerTokenResolver(@Value("${pay.jwt.cookie-name}") String cookieName) {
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
