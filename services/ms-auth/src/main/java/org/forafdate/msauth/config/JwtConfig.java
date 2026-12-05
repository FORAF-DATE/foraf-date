package org.forafdate.msauth.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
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
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.StringUtils;

@Configuration
public class JwtConfig {

    public static final String EXPIRED_ERROR_CODE = "session_expired";

    private final String issuer;
    private final String audience;
    private final String keyId;
    private final String privateKeyB64;
    private final String publicKeyB64;

    public JwtConfig(@Value("${auth.jwt.issuer}") String issuer,
                     @Value("${auth.jwt.audience}") String audience,
                     @Value("${auth.jwt.key-id}") String keyId,
                     @Value("${auth.jwt.private-key-b64}") String privateKeyB64,
                     @Value("${auth.jwt.public-key-b64}") String publicKeyB64) {
        this.issuer = requireText(issuer, "auth.jwt.issuer");
        this.audience = requireText(audience, "auth.jwt.audience");
        this.keyId = requireText(keyId, "auth.jwt.key-id");
        this.privateKeyB64 = requireText(privateKeyB64, "auth.jwt.private-key-b64");
        this.publicKeyB64 = requireText(publicKeyB64, "auth.jwt.public-key-b64");
    }

    @Bean
    public JwtEncoder jwtEncoder() {
        RSAKey rsaKey = new RSAKey.Builder(publicKey())
                .privateKey(privateKey())
                .keyID(keyId)
                .build();
        JWKSource<SecurityContext> jwkSource = new ImmutableJWKSet<>(new JWKSet(rsaKey));
        return new NimbusJwtEncoder(jwkSource);
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(publicKey())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(jwtValidator());
        return decoder;
    }

    public String issuer() {
        return issuer;
    }

    public String audience() {
        return audience;
    }

    public String keyId() {
        return keyId;
    }

    private OAuth2TokenValidator<Jwt> jwtValidator() {
        OAuth2TokenValidator<Jwt> issuerValidator = new JwtIssuerValidator(issuer);
        OAuth2TokenValidator<Jwt> audienceValidator = token -> token.getAudience().contains(audience)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "The required audience is missing", null));
        OAuth2TokenValidator<Jwt> expirationValidator = token -> {
            Instant expiresAt = token.getExpiresAt();
            return expiresAt != null && expiresAt.isAfter(Instant.now())
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(
                            new OAuth2Error(EXPIRED_ERROR_CODE, "JWT expired", null));
        };
        return new DelegatingOAuth2TokenValidator<>(issuerValidator, audienceValidator, expirationValidator);
    }

    private RSAPrivateKey privateKey() {
        try {
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            return (RSAPrivateKey) keyFactory.generatePrivate(
                    new PKCS8EncodedKeySpec(decodeKeyMaterial(privateKeyB64)));
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to load auth.jwt.private-key-b64 as a PKCS#8 RSA key",
                    exception);
        }
    }

    private RSAPublicKey publicKey() {
        try {
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            return (RSAPublicKey) keyFactory.generatePublic(
                    new X509EncodedKeySpec(decodeKeyMaterial(publicKeyB64)));
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to load auth.jwt.public-key-b64 as an X.509 RSA key",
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
