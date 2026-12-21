package org.foraf.srvc.infrastructure.config;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import org.foraf.srvc.infrastructure.security.AuthSessionStatus;
import org.foraf.srvc.infrastructure.security.SessionCheckingJwtDecoder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.util.StringUtils;

/** Validates RS256 JWTs issued by MS-Auth locally, using only its public key. */
@Configuration
public class JwtConfig {

    private final String issuer;
    private final String audience;
    private final String publicKeyB64;

    public JwtConfig(@Value("${srvc.jwt.issuer}") String issuer,
                     @Value("${srvc.jwt.audience}") String audience,
                     @Value("${srvc.jwt.public-key-b64}") String publicKeyB64) {
        this.issuer = requireText(issuer, "srvc.jwt.issuer");
        this.audience = requireText(audience, "srvc.jwt.audience");
        this.publicKeyB64 = requireText(publicKeyB64, "srvc.jwt.public-key-b64");
    }

    @Bean
    public JwtDecoder jwtDecoder(AuthSessionStatus sessions) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(publicKey())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(jwtValidator());
        return new SessionCheckingJwtDecoder(decoder, sessions);
    }

    private OAuth2TokenValidator<Jwt> jwtValidator() {
        OAuth2TokenValidator<Jwt> issuerValidator = new JwtIssuerValidator(issuer);
        OAuth2TokenValidator<Jwt> audienceValidator = token ->
                token.getAudience() != null && token.getAudience().contains(audience)
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(
                                new OAuth2Error("invalid_token", "The required audience is missing", null));
        OAuth2TokenValidator<Jwt> expirationValidator = token -> {
            Instant expiresAt = token.getExpiresAt();
            return expiresAt != null && expiresAt.isAfter(Instant.now())
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(
                            new OAuth2Error("invalid_token", "JWT expired", null));
        };
        return new DelegatingOAuth2TokenValidator<>(issuerValidator, audienceValidator, expirationValidator);
    }

    private RSAPublicKey publicKey() {
        try {
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            return (RSAPublicKey) keyFactory.generatePublic(
                    new X509EncodedKeySpec(decodeKeyMaterial(publicKeyB64)));
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to load srvc.jwt.public-key-b64 as an X.509 RSA key",
                    exception);
        }
    }

    private static byte[] decodeKeyMaterial(String keyMaterial) {
        if (keyMaterial.contains("-----BEGIN")) {
            return decodePem(keyMaterial);
        }
        byte[] decoded;
        try {
            decoded = Base64.getMimeDecoder().decode(keyMaterial.trim());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("JWT key material must be base64 encoded", exception);
        }
        String text = new String(decoded, StandardCharsets.US_ASCII);
        return text.contains("-----BEGIN") ? decodePem(text) : decoded;
    }

    private static byte[] decodePem(String pem) {
        String pemBody = pem
                .replaceAll("-----BEGIN [^-]+-----", "")
                .replaceAll("-----END [^-]+-----", "")
                .replaceAll("\\s", "");
        try {
            return Base64.getDecoder().decode(pemBody);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("JWT key material contains an invalid PEM body", exception);
        }
    }

    private static String requireText(String value, String property) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalStateException(property + " is required");
        }
        return value.trim();
    }
}
