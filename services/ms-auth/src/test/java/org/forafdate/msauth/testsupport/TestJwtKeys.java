package org.forafdate.msauth.testsupport;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import org.springframework.test.context.DynamicPropertyRegistry;

public final class TestJwtKeys {

    public static final String ISSUER = "ms-auth-test";
    public static final String AUDIENCE = "foraf-date-test";
    public static final String KEY_ID = "test-key";

    private static final KeyPair KEY_PAIR = generateKeyPair();
    private static final String PRIVATE_KEY_B64 = encodePem("PRIVATE KEY", KEY_PAIR.getPrivate().getEncoded());
    private static final String PUBLIC_KEY_B64 = encodePem("PUBLIC KEY", KEY_PAIR.getPublic().getEncoded());

    private TestJwtKeys() {
    }

    public static void register(DynamicPropertyRegistry registry) {
        registry.add("auth.jwt.issuer", () -> ISSUER);
        registry.add("auth.jwt.audience", () -> AUDIENCE);
        registry.add("auth.jwt.key-id", () -> KEY_ID);
        registry.add("auth.jwt.private-key-b64", () -> PRIVATE_KEY_B64);
        registry.add("auth.jwt.public-key-b64", () -> PUBLIC_KEY_B64);
    }

    public static String privateKeyB64() {
        return PRIVATE_KEY_B64;
    }

    public static String publicKeyB64() {
        return PUBLIC_KEY_B64;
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
