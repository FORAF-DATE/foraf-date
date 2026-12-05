package org.forafdate.msauth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.config.JwtConfig;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.testsupport.TestJwtKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class JwtTokenServiceUnitTest {

    private JwtConfig jwtConfig;
    private JwtTokenService service;
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp() {
        jwtConfig = new JwtConfig(
                TestJwtKeys.ISSUER,
                TestJwtKeys.AUDIENCE,
                TestJwtKeys.KEY_ID,
                TestJwtKeys.privateKeyB64(),
                TestJwtKeys.publicKeyB64()
        );
        jwtDecoder = jwtConfig.jwtDecoder();
        service = new JwtTokenService(jwtConfig.jwtEncoder(), jwtDecoder, jwtConfig);
    }

    @Test
    void issuesAndDecodesAnRs256TokenWithSessionClaims() {
        UserEntity user = patient();
        UUID sessionId = UUID.randomUUID();
        OffsetDateTime issuedAt = OffsetDateTime.now();
        OffsetDateTime expiresAt = issuedAt.plusHours(24);

        String token = service.issue(user, sessionId, issuedAt, expiresAt);
        Jwt decoded = jwtDecoder.decode(token);
        JwtTokenService.JwtClaims claims = service.decode(token);

        assertEquals("RS256", decoded.getHeaders().get("alg"));
        assertEquals(TestJwtKeys.KEY_ID, decoded.getHeaders().get("kid"));
        assertEquals(TestJwtKeys.ISSUER, decoded.getClaimAsString("iss"));
        assertEquals(TestJwtKeys.AUDIENCE, decoded.getAudience().iterator().next());
        assertEquals(user.getId().toString(), claims.subject());
        assertEquals(sessionId.toString(), claims.jti());
        assertEquals(user.getUsername(), claims.username());
        assertEquals(user.getRole().name(), claims.role());
    }

    @Test
    void rejectsTamperedSignatureAsInvalid() {
        String token = service.issue(patient(), UUID.randomUUID(), OffsetDateTime.now(),
                OffsetDateTime.now().plusHours(1));
        String tampered = tamperSignature(token);

        ApiException exception = assertThrows(ApiException.class, () -> service.decode(tampered));

        assertEquals(ErrorCode.SESSION_INVALID, exception.code());
    }

    @Test
    void rejectsExpiredTokenAsExpired() {
        OffsetDateTime now = OffsetDateTime.now();
        String token = service.issue(patient(), UUID.randomUUID(), now.minusMinutes(10), now.minusMinutes(1));

        ApiException exception = assertThrows(ApiException.class, () -> service.decode(token));

        assertEquals(ErrorCode.SESSION_EXPIRED, exception.code());
    }

    @Test
    void rejectsWrongIssuerAsInvalid() {
        JwtTokenService wrongIssuer = new JwtTokenService(jwtConfig.jwtEncoder(), jwtDecoder,
                "other-issuer", TestJwtKeys.AUDIENCE, TestJwtKeys.KEY_ID);
        String token = wrongIssuer.issue(patient(), UUID.randomUUID(), OffsetDateTime.now(),
                OffsetDateTime.now().plusHours(1));

        ApiException exception = assertThrows(ApiException.class, () -> service.decode(token));

        assertEquals(ErrorCode.SESSION_INVALID, exception.code());
    }

    @Test
    void rejectsWrongAudienceAsInvalid() {
        JwtTokenService wrongAudience = new JwtTokenService(jwtConfig.jwtEncoder(), jwtDecoder,
                TestJwtKeys.ISSUER, "other-audience", TestJwtKeys.KEY_ID);
        String token = wrongAudience.issue(patient(), UUID.randomUUID(), OffsetDateTime.now(),
                OffsetDateTime.now().plusHours(1));

        ApiException exception = assertThrows(ApiException.class, () -> service.decode(token));

        assertEquals(ErrorCode.SESSION_INVALID, exception.code());
    }

    @Test
    void wiresJwtBeansThroughSpring() {
        new ApplicationContextRunner()
                .withUserConfiguration(JwtConfig.class, JwtTokenService.class)
                .withPropertyValues(
                        "auth.jwt.issuer=" + TestJwtKeys.ISSUER,
                        "auth.jwt.audience=" + TestJwtKeys.AUDIENCE,
                        "auth.jwt.key-id=" + TestJwtKeys.KEY_ID,
                        "auth.jwt.private-key-b64=" + TestJwtKeys.privateKeyB64(),
                        "auth.jwt.public-key-b64=" + TestJwtKeys.publicKeyB64())
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    assertNotNull(context.getBean(JwtTokenService.class));
                    assertNotNull(context.getBean(JwtDecoder.class));
                });
    }

    @Test
    void rejectsMissingKeysAtStartup() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new JwtConfig(TestJwtKeys.ISSUER, TestJwtKeys.AUDIENCE, TestJwtKeys.KEY_ID,
                        "", TestJwtKeys.publicKeyB64()));

        assertEquals("auth.jwt.private-key-b64 is required", exception.getMessage());
    }

    private static UserEntity patient() {
        return new UserEntity(UUID.randomUUID(), "ana.vera", "stored-hash", Role.PATIENT, AccountStatus.ACTIVE);
    }

    private static String tamperSignature(String token) {
        String[] parts = token.split("\\.");
        char[] signature = parts[2].toCharArray();
        signature[0] = signature[0] == 'A' ? 'B' : 'A';
        return parts[0] + "." + parts[1] + "." + new String(signature);
    }
}
