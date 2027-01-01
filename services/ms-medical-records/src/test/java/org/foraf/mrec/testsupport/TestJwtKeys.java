package org.foraf.mrec.testsupport;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import org.springframework.test.context.DynamicPropertyRegistry;

/** Generates an RSA key pair per test run and signs the JWTs MS-Auth would issue. */
public final class TestJwtKeys {

    public static final String ISSUER = "ms-auth-test";
    public static final String AUDIENCE = "foraf-date-test";

    private static final KeyPair KEY_PAIR = generateKeyPair();
    private static final KeyPair OTHER_KEY_PAIR = generateKeyPair();

    private TestJwtKeys() {
    }

    /** Points the service JWT validation at the test public key. */
    public static void register(DynamicPropertyRegistry registry) {
        registry.add("mrec.jwt.issuer", () -> ISSUER);
        registry.add("mrec.jwt.audience", () -> AUDIENCE);
        registry.add("mrec.jwt.public-key-b64",
                () -> Base64.getEncoder().encodeToString(KEY_PAIR.getPublic().getEncoded()));
    }

    /** A valid token of a known account. */
    public static String token(String role, UUID subject) {
        return sign(KEY_PAIR, subject.toString(), role, ISSUER, AUDIENCE, Instant.now().plusSeconds(3600));
    }

    /** A valid token; the role is the MS-Auth role name, for example {@code ADMINISTRATOR} or {@code PATIENT}. */
    public static String token(String role) {
        return sign(KEY_PAIR, UUID.randomUUID().toString(), role, ISSUER, AUDIENCE, Instant.now().plusSeconds(3600));
    }

    public static String expiredToken(String role) {
        return sign(KEY_PAIR, UUID.randomUUID().toString(), role, ISSUER, AUDIENCE, Instant.now().minusSeconds(60));
    }

    public static String tokenSignedWithAnotherKey(String role) {
        return sign(OTHER_KEY_PAIR, UUID.randomUUID().toString(), role, ISSUER, AUDIENCE,
                Instant.now().plusSeconds(3600));
    }

    public static String wrongAudienceToken(String role) {
        return sign(KEY_PAIR, UUID.randomUUID().toString(), role, ISSUER, "another-audience",
                Instant.now().plusSeconds(3600));
    }

    private static String sign(KeyPair keyPair, String subject, String role, String issuer, String audience,
                               Instant expiresAt) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .audience(audience)
                .subject(subject)
                .jwtID(UUID.randomUUID().toString())
                .claim("role", role)
                .issueTime(new Date())
                .expirationTime(Date.from(expiresAt))
                .build();
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
            jwt.sign(new RSASSASigner((RSAPrivateKey) keyPair.getPrivate()));
            return jwt.serialize();
        } catch (JOSEException exception) {
            throw new IllegalStateException("Unable to sign the test JWT", exception);
        }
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
}
