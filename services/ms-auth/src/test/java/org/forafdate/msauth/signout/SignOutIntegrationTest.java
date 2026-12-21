package org.forafdate.msauth.signout;

import org.forafdate.msauth.model.AuthSessionEntity;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.forafdate.msauth.service.SessionTokenGenerator;
import org.forafdate.msauth.testsupport.TestJwtKeys;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
class SignOutIntegrationTest {

    private static final String PASSWORD = "Example password 42";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        TestJwtKeys.register(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthSessionRepository authSessionRepository;

    @Autowired
    private SessionTokenGenerator tokenGenerator;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void revokesPresentedSessionAndKeepsOtherSessionsValid() throws Exception {
        String username = "logout.patient";
        registerPatient(username);
        String revokedToken = signInAndGetToken(username);
        String activeToken = signInAndGetToken(username);

        // Without CSRF token, should fail
        mockMvc.perform(post("/api/auth/logout")
                        .cookie(new jakarta.servlet.http.Cookie("foraf_session", revokedToken)))
                .andExpect(status().isForbidden());
        
        // The session is still valid
        getMe("Bearer " + revokedToken).andExpect(status().isOk());

        // With CSRF header, should succeed
        MvcResult logoutResult = mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer " + revokedToken)
                        .header("X-Session-Request", "1"))
                .andExpect(status().isNoContent())
                .andReturn();
        
        assertTrue(logoutResult.getResponse().getHeader("Set-Cookie").contains("Max-Age=0"));

        String revokedHash = tokenGenerator.hash(revokedToken);
        assertTrue(revokedHash.matches("[0-9a-f]{64}"));
        AuthSessionEntity revokedSession = authSessionRepository
                .findByTokenHash(revokedHash)
                .orElseThrow();
        AuthSessionEntity activeSession = authSessionRepository
                .findByTokenHash(tokenGenerator.hash(activeToken))
                .orElseThrow();
        assertNotNull(revokedSession.getRevokedAt());
        assertNull(activeSession.getRevokedAt());

        assertError(getMe("Bearer " + revokedToken), 401, "SESSION_INVALID", null);

        MvcResult activeResult = getMe("Bearer " + activeToken)
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(activeResult.getResponse().getContentAsString());
        assertEquals(username, body.get("username").asText());
    }

    @Test
    void theSessionStatusAnswersForAnyRoleAndRejectsRevokedSessions() throws Exception {
        String username = "logout.status";
        registerPatient(username);
        String token = signInAndGetToken(username);

        mockMvc.perform(get("/api/auth/session").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/session")).andExpect(status().isUnauthorized());

        postLogout("Bearer " + token).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/session").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsTamperedTokenWithoutRevokingTheSession() throws Exception {
        String username = "logout.tampered";
        registerPatient(username);
        String token = signInAndGetToken(username);

        assertError(postLogout("Bearer " + TestJwtKeys.tamperedSignature(token)),
                401, "SESSION_INVALID", null);

        AuthSessionEntity session = authSessionRepository.findByTokenHash(tokenGenerator.hash(token)).orElseThrow();
        assertNull(session.getRevokedAt());
        getMe("Bearer " + token).andExpect(status().isOk());
    }

    @Test
    void rejectsLogoutWithoutBearerToken() throws Exception {
        assertError(postLogout(null), 401, "SESSION_REQUIRED", null);
    }

    private void registerPatient(String username) throws Exception {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("username", username);
        payload.put("password", PASSWORD);
        payload.put("passwordConfirmation", PASSWORD);
        mockMvc.perform(post("/api/auth/patients/registration")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(payload)))
                .andExpect(status().isCreated());
    }

    private String signInAndGetToken(String username) throws Exception {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("username", username);
        payload.put("password", PASSWORD);
        
        MvcResult result = mockMvc.perform(post("/api/auth/patients/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Session-Request", "1")
                        .content(toJson(payload)))
                .andExpect(status().isOk())
                .andReturn();
        
        // Extract token from cookie
        String cookie = result.getResponse().getHeader("Set-Cookie");
        return extractTokenFromCookie(cookie);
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
        return cookie;
    }

    private org.springframework.test.web.servlet.ResultActions postLogout(String authorization) throws Exception {
        if (authorization != null) {
            return mockMvc.perform(post("/api/auth/logout")
                    .header("Authorization", authorization));
        }
        return mockMvc.perform(post("/api/auth/logout"));
    }

    private org.springframework.test.web.servlet.ResultActions getMe(String authorization) throws Exception {
        return mockMvc.perform(get("/api/auth/patients/me")
                .header("Authorization", authorization));
    }

    private String toJson(Map<String, String> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private void assertError(org.springframework.test.web.servlet.ResultActions resultActions, int status, String code, String field)
            throws Exception {
        MvcResult result = resultActions.andExpect(status().is4xxClientError()).andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(code, body.get("code").asText());
        if (field == null) {
            assertTrue(!body.has("field") || body.get("field").isNull());
        } else {
            assertEquals(field, body.get("field").asText());
        }
    }
}