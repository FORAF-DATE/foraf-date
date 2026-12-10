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
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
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
    private TestRestTemplate restTemplate;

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

        HttpHeaders logoutHeaders = new HttpHeaders();
        logoutHeaders.set(HttpHeaders.COOKIE, "foraf_session=" + revokedToken);
        ResponseEntity<String> withoutCsrf = restTemplate.exchange(
                "/api/auth/logout", HttpMethod.POST, new HttpEntity<>(logoutHeaders), String.class);
        assertEquals(HttpStatus.FORBIDDEN.value(), withoutCsrf.getStatusCode().value());
        assertEquals(HttpStatus.NO_CONTENT.value(), checkInternalSession(revokedToken));

        logoutHeaders.set("X-Session-Request", "1");
        ResponseEntity<String> logoutResponse = restTemplate.exchange(
                "/api/auth/logout", HttpMethod.POST, new HttpEntity<>(logoutHeaders), String.class);
        assertEquals(HttpStatus.NO_CONTENT.value(), logoutResponse.getStatusCode().value());
        assertNull(logoutResponse.getBody());
        assertTrue(logoutResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE).contains("Max-Age=0"));
        assertEquals(HttpStatus.UNAUTHORIZED.value(), checkInternalSession(revokedToken));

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

        assertError(getMe("Bearer " + revokedToken), HttpStatus.UNAUTHORIZED.value(), "SESSION_INVALID", null);

        ResponseEntity<String> activeResponse = getMe("Bearer " + activeToken);
        assertEquals(HttpStatus.OK.value(), activeResponse.getStatusCode().value());
        JsonNode body = objectMapper.readTree(activeResponse.getBody());
        assertEquals(username, body.get("username").asText());
    }

    @Test
    void rejectsTamperedTokenWithoutRevokingTheSession() throws Exception {
        String username = "logout.tampered";
        registerPatient(username);
        String token = signInAndGetToken(username);

        assertError(postLogout("Bearer " + TestJwtKeys.tamperedSignature(token)),
                HttpStatus.UNAUTHORIZED.value(), "SESSION_INVALID", null);

        AuthSessionEntity session = authSessionRepository.findByTokenHash(tokenGenerator.hash(token)).orElseThrow();
        assertNull(session.getRevokedAt());
        assertEquals(HttpStatus.OK.value(), getMe("Bearer " + token).getStatusCode().value());
    }

    @Test
    void rejectsLogoutWithoutBearerToken() throws Exception {
        assertError(postLogout(null), HttpStatus.UNAUTHORIZED.value(), "SESSION_REQUIRED", null);
    }

    private void registerPatient(String username) {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("username", username);
        payload.put("password", PASSWORD);
        payload.put("passwordConfirmation", PASSWORD);
        ResponseEntity<String> response = postJson("/api/auth/patients/registration", payload);
        assertEquals(HttpStatus.CREATED.value(), response.getStatusCode().value());
    }

    private static String sessionCookie(ResponseEntity<String> response) {
        return java.net.HttpCookie.parse(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).getFirst().getValue();
    }

    private String signInAndGetToken(String username) throws Exception {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("username", username);
        payload.put("password", PASSWORD);
        ResponseEntity<String> response = postJson("/api/auth/patients/login", payload);
        assertEquals(HttpStatus.OK.value(), response.getStatusCode().value());
        return sessionCookie(response);
    }

    private ResponseEntity<String> postJson(String path, Map<String, String> payload) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Session-Request", "1");
        return restTemplate.postForEntity(path, new HttpEntity<>(toJson(payload), headers), String.class);
    }

    private ResponseEntity<String> postLogout(String authorization) {
        HttpHeaders headers = new HttpHeaders();
        if (authorization != null) {
            headers.set("Authorization", authorization);
        }
        return restTemplate.exchange(
                "/api/auth/logout",
                HttpMethod.POST,
                new HttpEntity<>(headers),
                String.class
        );
    }

    private ResponseEntity<String> getMe(String authorization) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", authorization);
        return restTemplate.exchange(
                "/api/auth/patients/me",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class
        );
    }

    private int checkInternalSession(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange("/internal/auth/patient-session", HttpMethod.GET,
                new HttpEntity<>(headers), String.class).getStatusCode().value();
    }

    private String toJson(Map<String, String> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private void assertError(ResponseEntity<String> response, int status, String code, String field)
            throws Exception {
        assertEquals(status, response.getStatusCode().value());
        JsonNode body = objectMapper.readTree(response.getBody());
        assertEquals(code, body.get("code").asText());
        if (field == null) {
            assertNull(body.get("field"));
        } else {
            assertEquals(field, body.get("field").asText());
        }
    }
}
