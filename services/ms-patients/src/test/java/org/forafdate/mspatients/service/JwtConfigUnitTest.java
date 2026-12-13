package org.forafdate.mspatients.service;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.forafdate.mspatients.config.JwtConfig;
import org.forafdate.mspatients.testsupport.TestJwtKeys;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The public key arrives as configuration, in more than one form; a wrong one must stop the service at startup. */
class JwtConfigUnitTest {

    private static final String ENCODED_PEM = TestJwtKeys.publicKeyB64();
    private static final String PEM = new String(Base64.getDecoder().decode(ENCODED_PEM), StandardCharsets.US_ASCII);

    @Test
    void readsTheKeyAsPemAsPlainBase64AndAsBase64EncodedPem() {
        String plain = PEM.replaceAll("-----[^-]+-----", "").replaceAll("\\s", "");

        for (String key : new String[] {PEM, plain, ENCODED_PEM}) {
            assertDoesNotThrow(() -> config(key).jwtDecoder()
                    .decode(TestJwtKeys.token(UUID.randomUUID(), "PATIENT")));
        }
    }

    @Test
    void refusesToStartWithoutAUsableKey() {
        assertThrows(IllegalStateException.class, () -> config(" "));
        for (String key : new String[] {"bm90IGEga2V5",
                "-----BEGIN PUBLIC KEY-----\n***\n-----END PUBLIC KEY-----"}) {
            assertThrows(IllegalStateException.class, () -> config(key).jwtDecoder(), key);
        }
    }

    private static JwtConfig config(String key) {
        return new JwtConfig(TestJwtKeys.ISSUER, TestJwtKeys.AUDIENCE, TestJwtKeys.KEY_ID, key);
    }
}
