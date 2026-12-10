package org.forafdate.msauth.signin;

import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.model.AuthSessionEntity;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.forafdate.msauth.repository.UserRepository;
import org.forafdate.msauth.service.JwtTokenService;
import org.forafdate.msauth.service.SessionTokenGenerator;
import org.forafdate.msauth.testsupport.TestJwtKeys;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class PatientSignInIntegrationTest {

    private static final String PASSWORD = "Example password 42";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("auth.cors.allowed-origins", () -> "http://localhost,https://localhost,capacitor://localhost,android-app://org.forafdate.patient");
        TestJwtKeys.register(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AuthSessionRepository authSessionRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private SessionTokenGenerator tokenGenerator;

    @Autowired
    private JwtTokenService jwtTokenService;

    @Autowired
    private JwtDecoder jwtDecoder;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void signsInPatientAndPersistsHashedSession() throws Exception {
        registerPatient("patient.signin");
        
        MvcResult result = mockMvc.perform(post("/api/auth/patients/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Session-Request", "1")
                        .content(toJson(Map.of("username", "patient.signin", "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertFalse(body.has("token"));
        
        String cookie = result.getResponse().getHeader("Set-Cookie");
        assertTrue(cookie != null && !cookie.isEmpty());
        String token = extractTokenFromCookie(cookie);
        
        assertEquals("patient.signin", body.get("username").asText());
        assertFalse(token.isBlank());

        String hash = tokenGenerator.hash(token);
        assertEquals(64, hash.length());
        assertTrue(hash.matches("[0-9a-f]{64}"));
        assertNotEquals(token, hash);
        AuthSessionEntity session = authSessionRepository.findByTokenHash(hash).orElseThrow();
        assertEquals(hash, session.getTokenHash());
        assertEquals("patient.signin", session.getUser().getUsername());
        assertNull(session.getRevokedAt());
        assertTrue(session.getExpiresAt().isAfter(OffsetDateTime.now().plusMinutes(1439)));

        Jwt jwt = jwtDecoder.decode(token);
        assertEquals("RS256", jwt.getHeaders().get("alg"));
        assertEquals(TestJwtKeys.KEY_ID, jwt.getHeaders().get("kid"));
        assertEquals(TestJwtKeys.ISSUER, jwt.getClaimAsString("iss"));
        assertTrue(jwt.getAudience().contains(TestJwtKeys.AUDIENCE));
        assertEquals(session.getUser().getId().toString(), jwt.getSubject());
        assertEquals(session.getId().toString(), jwt.getId());
        assertEquals("patient.signin", jwt.getClaimAsString("username"));
        assertEquals("PATIENT", jwt.getClaimAsString("role"));
        assertTrue(jwt.getExpiresAt().isAfter(OffsetDateTime.now().plusMinutes(1439).toInstant()));
    }

    @Test
    void rejectsUnknownUsername() throws Exception {
        assertError(
                postLogin("unknown.patient", PASSWORD),
                422,
                "INVALID_CREDENTIALS"
        );
    }

    @Test
    void rejectsWrongPassword() throws Exception {
        registerPatient("wrong.password");
        assertError(
                postLogin("wrong.password", "Wrong password 42"),
                422,
                "INVALID_CREDENTIALS"
        );
    }

    @ParameterizedTest
    @MethodSource("nonActiveAccounts")
    void rejectsInactiveAndDisabledAccounts(AccountStatus status, String code, String username) throws Exception {
        saveUser(username, Role.PATIENT, status);
        assertError(postLogin(username, PASSWORD), 403, code);
    }

    @Test
    void rejectsStaffAccountOnPatientLogin() throws Exception {
        saveUser("staff.member", Role.RECEPTIONIST, AccountStatus.ACTIVE);
        assertError(
                postLogin("staff.member", PASSWORD),
                403,
                "ACCOUNT_TYPE_FORBIDDEN"
        );
    }

    @Test
    void rejectsMissingUsername() throws Exception {
        assertError(
                postLogin(null, PASSWORD),
                400,
                "REQUIRED"
        );
    }

    @Test
    void rejectsMissingPassword() throws Exception {
        assertError(
                postLogin("patient.signin", null),
                400,
                "REQUIRED"
        );
    }

    @Test
    void rejectsMalformedJson() throws Exception {
        mockMvc.perform(post("/api/auth/patients/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Session-Request", "1")
                        .content("{ not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void acceptsValidSessionOnProtectedRequest() throws Exception {
        String username = "me.patient";
        registerPatient(username);
        String token = signInAndGetToken(username);

        MvcResult result = mockMvc.perform(get("/api/auth/patients/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(username, body.get("username").asText());
    }

    @Test
    void rejectsExpiredSession() throws Exception {
        String username = "expired.patient";
        registerPatient(username);
        UserEntity user = userRepository.findByUsername(username).orElseThrow();
        UUID sessionId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime createdAt = now.minusMinutes(10);
        OffsetDateTime expiresAt = now.minusMinutes(1);
        String token = jwtTokenService.issue(user, sessionId, createdAt, expiresAt);
        authSessionRepository.saveAndFlush(new AuthSessionEntity(
                sessionId,
                user,
                tokenGenerator.hash(token),
                createdAt,
                expiresAt
        ));

        assertError(getMe("Bearer " + token), 401, "SESSION_EXPIRED");
    }

    @Test
    void rejectsMissingInvalidAndRevokedSessions() throws Exception {
        assertError(getMe(null), 401, "SESSION_REQUIRED");
        assertError(getMe("Basic xyz"), 401, "SESSION_REQUIRED");
        assertError(getMe("Bearer " + TestJwtKeys.MALFORMED_TOKEN), 401, "SESSION_INVALID");

        String username = "revoked.patient";
        registerPatient(username);
        UserEntity user = userRepository.findByUsername(username).orElseThrow();
        UUID sessionId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plusHours(1);
        String token = jwtTokenService.issue(user, sessionId, now.minusMinutes(5), expiresAt);
        authSessionRepository.saveAndFlush(new AuthSessionEntity(
                sessionId,
                user,
                tokenGenerator.hash(token),
                now.minusMinutes(5),
                expiresAt,
                now.minusMinutes(1)
        ));

        assertError(getMe("Bearer " + token), 401, "SESSION_INVALID");
    }

    @Test
    void rejectsTamperedTokensAndTokensWithWrongIssuerOrAudience() throws Exception {
        String username = "forged.patient";
        registerPatient(username);
        String valid = signInAndGetToken(username);

        assertError(getMe("Bearer " + TestJwtKeys.tamperedSignature(valid)), 401, "SESSION_INVALID");
        assertError(getMe("Bearer " + TestJwtKeys.wrongIssuerToken()), 401, "SESSION_INVALID");
        assertError(getMe("Bearer " + TestJwtKeys.wrongAudienceToken()), 401, "SESSION_INVALID");
    }

    @Test
    void rejectsStaffRoleTokenOnPatientRoute() throws Exception {
        UserEntity staff = saveUser("staff.token.patient", Role.RECEPTIONIST, AccountStatus.ACTIVE);
        UUID sessionId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plusHours(1);
        String token = jwtTokenService.issue(staff, sessionId, now.minusMinutes(1), expiresAt);
        authSessionRepository.saveAndFlush(new AuthSessionEntity(
                sessionId,
                staff,
                tokenGenerator.hash(token),
                now.minusMinutes(1),
                expiresAt
        ));

        assertError(getMe("Bearer " + token), 401, "SESSION_INVALID");
    }

    private String extractTokenFromCookie(String cookie) {
        if (cookie == null) return null;
        String[] parts = cookie.split(";");
        for (String part : parts) {
            part = part.trim();
            if (part.startsWith("foraf_session=")) {
                return part.substring(14);
            }
        }
        // Try full cookie if it doesn't contain the expected prefix
        return cookie;
    }

    private void registerPatient(String username) throws Exception {
        mockMvc.perform(post("/api/auth/patients/registration")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of(
                                "username", username,
                                "password", PASSWORD,
                                "passwordConfirmation", PASSWORD))))
                .andExpect(status().isCreated());
    }

    private String signInAndGetToken(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/patients/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Session-Request", "1")
                        .content(toJson(Map.of("username", username, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        
        String cookie = result.getResponse().getHeader("Set-Cookie");
        return extractTokenFromCookie(cookie);
    }

    private UserEntity saveUser(String username, Role role, AccountStatus status) {
        return userRepository.saveAndFlush(new UserEntity(
                UUID.randomUUID(),
                username,
                passwordEncoder.encode(PASSWORD),
                role == Role.PATIENT ? null : "Staff Member",
                role,
                status
        ));
    }

    private MvcResult postLogin(String username, String password) throws Exception {
        Map<String, String> payload = new LinkedHashMap<>();
        if (username != null) payload.put("username", username);
        if (password != null) payload.put("password", password);
        
        return mockMvc.perform(post("/api/auth/patients/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Session-Request", "1")
                        .content(toJson(payload)))
                .andReturn();
    }

    private MvcResult getMe(String authorization) throws Exception {
        if (authorization != null) {
            return mockMvc.perform(get("/api/auth/patients/me")
                    .header("Authorization", authorization)).andReturn();
        }
        return mockMvc.perform(get("/api/auth/patients/me")).andReturn();
    }

    private String toJson(Map<String, String> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private void assertError(MvcResult result, int status, String code) throws Exception {
        assertEquals(status, result.getResponse().getStatus());
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(code, body.get("code").asText());
    }

    private static Stream<Arguments> nonActiveAccounts() {
        return Stream.of(
                Arguments.of(AccountStatus.INACTIVE, "ACCOUNT_INACTIVE", "inactive.patient"),
                Arguments.of(AccountStatus.DISABLED, "ACCOUNT_DISABLED", "disabled.patient")
        );
    }
}