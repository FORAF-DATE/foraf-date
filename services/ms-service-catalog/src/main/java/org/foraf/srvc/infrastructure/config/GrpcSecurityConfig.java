package org.foraf.srvc.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.grpc.server.security.AuthenticationProcessInterceptor;
import org.springframework.grpc.server.security.GrpcSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

/**
 * Protects every gRPC method with the same JWT validation and role mapping used by the REST API. The callers of the
 * validation method are staff, patients, and other services, so any of those roles may call it. The list of services
 * by specialty is for the specialist profile, edited by administrators and ophthalmologists.
 */
@Configuration
public class GrpcSecurityConfig {

    @Bean
    @GlobalServerInterceptor
    AuthenticationProcessInterceptor grpcSecurityFilterChain(GrpcSecurity grpc,
                                                              JwtAuthenticationConverter jwtAuthenticationConverter)
            throws Exception {
        return grpc
                .authorizeRequests(requests -> requests
                        .methods("ophthalmology.catalog.v1.CatalogValidationService/ListServicesBySpecialties")
                        .hasAnyAuthority("ROLE_ADMIN", "ROLE_OPHTHALMOLOGIST", "ROLE_RECEPTIONIST", "ROLE_PATIENT",
                                "ROLE_INTERNAL_SERVICE")
                        .allRequests().hasAnyAuthority("ROLE_ADMIN", "ROLE_RECEPTIONIST", "ROLE_PATIENT",
                                "ROLE_INTERNAL_SERVICE"))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .build();
    }
}
