package org.forafdate.mspatients.testsupport;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;

public final class TestJwtKeys {

    public static final String ISSUER = "ms-auth-test";
    public static final String AUDIENCE = "foraf-date-test";
    public static final String KEY_ID = "test-key";
    public static final String MALFORMED_TOKEN = "not-a-jwt";

    private static final KeyPair KEY_PAIR = generateKeyPair();
    private static final KeyPair OTHER_KEY_PAIR = generateKeyPair();
    private static final String PUBLIC_KEY_B64 = encodePem("PUBLIC KEY", KEY_PAIR.getPublic().getEncoded());
    private static final JwtEncoder ENCODER = encoder(KEY_PAIR, KEY_ID);
    private static final JwtEncoder OTHER_ENCODER = encoder(OTHER_KEY_PAIR, KEY_ID);
    private static final JwtEncoder WRONG_KID_ENCODER = encoder(KEY_PAIR, "other-key");

    private TestJwtKeys() {
    }

    public static String publicKeyB64() {
        return PUBLIC_KEY_B64;
    }

    public static void register(DynamicPropertyRegistry registry) {
        registry.add("patients.jwt.issuer", () -> ISSUER);
        registry.add("patients.jwt.audience", () -> AUDIENCE);
        registry.add("patients.jwt.key-id", () -> KEY_ID);
        registry.add("patients.jwt.public-key-b64", () -> PUBLIC_KEY_B64);
    }

    public static String token(UUID accountId, String role) {
        return token(accountId.toString(), role, ISSUER, AUDIENCE, KEY_ID,
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600), ENCODER);
    }

    public static String token(String subject, String role, String issuer, String audience, String keyId,
            Instant issuedAt, Instant expiresAt) {
        return token(subject, role, issuer, audience, keyId, issuedAt, expiresAt, ENCODER);
    }

    public static String expiredToken(UUID accountId) {
        return token(accountId.toString(), "PATIENT", ISSUER, AUDIENCE, KEY_ID,
                Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600), ENCODER);
    }

    public static String tokenSignedWithAnotherKey(UUID accountId) {
        return token(accountId.toString(), "PATIENT", ISSUER, AUDIENCE, KEY_ID,
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600), OTHER_ENCODER);
    }

    public static String wrongIssuerToken() {
        return token(UUID.randomUUID().toString(), "PATIENT", "other-issuer", AUDIENCE, KEY_ID,
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600), ENCODER);
    }

    public static String wrongAudienceToken() {
        return token(UUID.randomUUID().toString(), "PATIENT", ISSUER, "other-audience", KEY_ID,
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600), ENCODER);
    }

    public static String wrongKeyIdToken() {
        return token(UUID.randomUUID().toString(), "PATIENT", ISSUER, AUDIENCE, "other-key",
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600), WRONG_KID_ENCODER);
    }

    public static String nonUuidSubjectToken() {
        return token("not-a-uuid", "PATIENT", ISSUER, AUDIENCE, KEY_ID,
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600), ENCODER);
    }

    public static String tamperedSignature(String token) {
        String[] parts = token.split("\\.");
        char[] signature = parts[2].toCharArray();
        signature[0] = signature[0] == 'A' ? 'B' : 'A';
        return parts[0] + "." + parts[1] + "." + new String(signature);
    }

    private static String token(String subject, String role, String issuer, String audience, String keyId,
            Instant issuedAt, Instant expiresAt, JwtEncoder encoder) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(audience))
                .subject(subject)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("role", role)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256)
                .keyId(keyId)
                .build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private static JwtEncoder encoder(KeyPair keyPair, String keyId) {
        RSAKey rsaKey = new RSAKey.Builder((java.security.interfaces.RSAPublicKey) keyPair.getPublic())
                .privateKey((java.security.interfaces.RSAPrivateKey) keyPair.getPrivate())
                .keyID(keyId)
                .build();
        JWKSource<SecurityContext> jwkSource = new ImmutableJWKSet<>(new JWKSet(rsaKey));
        return new NimbusJwtEncoder(jwkSource);
    }

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("RSA is not available", exception);
        }
    }

    private static String encodePem(String type, byte[] der) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(der);
        String pem = "-----BEGIN " + type + "-----\n"
                + body + "\n"
                + "-----END " + type + "-----\n";
        return Base64.getEncoder().encodeToString(pem.getBytes(StandardCharsets.US_ASCII));
    }
}
