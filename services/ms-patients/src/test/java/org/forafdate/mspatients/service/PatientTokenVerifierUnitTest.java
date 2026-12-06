package org.forafdate.mspatients.service;

import java.util.UUID;
import org.forafdate.mspatients.config.JwtConfig;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.forafdate.mspatients.testsupport.TestJwtKeys;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PatientTokenVerifierUnitTest {

    private final PatientTokenVerifier verifier = verifier();

    @Test
    void returnsThePatientAccountForAValidToken() {
        UUID accountId = UUID.randomUUID();

        assertEquals(accountId, verifier.requirePatientAccount("Bearer " + TestJwtKeys.token(accountId, "PATIENT")));
    }

    @Test
    void rejectsMissingMalformedExpiredOrInvalidTokens() {
        assertUnauthenticated(null);
        assertUnauthenticated("Bearer ");
        assertUnauthenticated("Basic abc");
        assertUnauthenticated("Bearer " + TestJwtKeys.MALFORMED_TOKEN);
        assertUnauthenticated("Bearer " + TestJwtKeys.tamperedSignature(
                TestJwtKeys.token(UUID.randomUUID(), "PATIENT")));
        assertUnauthenticated("Bearer " + TestJwtKeys.expiredToken(UUID.randomUUID()));
        assertUnauthenticated("Bearer " + TestJwtKeys.tokenSignedWithAnotherKey(UUID.randomUUID()));
        assertUnauthenticated("Bearer " + TestJwtKeys.wrongIssuerToken());
        assertUnauthenticated("Bearer " + TestJwtKeys.wrongAudienceToken());
        assertUnauthenticated("Bearer " + TestJwtKeys.wrongKeyIdToken());
        assertUnauthenticated("Bearer " + TestJwtKeys.nonUuidSubjectToken());
    }

    @Test
    void rejectsRolesWithoutPatientAccess() {
        ProfileRequestException exception = assertThrows(ProfileRequestException.class,
                () -> verifier.requirePatientAccount("Bearer " + TestJwtKeys.token(UUID.randomUUID(), "RECEPTIONIST")));

        assertEquals(HttpStatus.FORBIDDEN, exception.status());
        assertEquals("FORBIDDEN", exception.getMessage());
    }

    private void assertUnauthenticated(String authorization) {
        ProfileRequestException exception = assertThrows(ProfileRequestException.class,
                () -> verifier.requirePatientAccount(authorization));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.status());
        assertEquals("UNAUTHENTICATED", exception.getMessage());
    }

    private static PatientTokenVerifier verifier() {
        JwtConfig config = new JwtConfig(TestJwtKeys.ISSUER, TestJwtKeys.AUDIENCE, TestJwtKeys.KEY_ID,
                TestJwtKeys.publicKeyB64());
        return new PatientTokenVerifier(config.jwtDecoder(), config, org.mockito.Mockito.mock(PatientSessionStatus.class));
    }
}
