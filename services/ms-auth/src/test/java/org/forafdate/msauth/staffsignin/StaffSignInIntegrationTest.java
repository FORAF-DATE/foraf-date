package org.forafdate.msauth.staffsignin;

import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.DirectoryIdentity;
import org.forafdate.msauth.model.AuthSessionEntity;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.forafdate.msauth.repository.UserRepository;
import org.forafdate.msauth.service.SessionTokenGenerator;
import org.forafdate.msauth.testsupport.TestJwtKeys;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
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
class StaffSignInIntegrationTest {

    private static final String PASSWORD = "Example password 42";
    private static final String LOGIN_PATH = "/api/auth/staff/login";
    private static final String ME_PATH = "/api/auth/staff/me";

    private static final FakeDirectory DIRECTORY = new FakeDirectory();

    @TestConfiguration
    static class DirectoryConfig {

        @Bean
        @Primary
        DirectoryClient directoryClient() {
            return DIRECTORY;
        }
    }

    /** In-memory stand-in for the staff directory: it accepts the shared test password. */
    private static final class FakeDirectory implements DirectoryClient {

        private final Map<String, String> groups = new ConcurrentHashMap<>();
        private final Set<String> disabled = ConcurrentHashMap.newKeySet();
        private volatile boolean unavailable;

        void add(String username, String group) {
            groups.put(username, group);
        }

        void disable(String username) {
            disabled.add(username);
        }

        void reset() {
            groups.clear();
            disabled.clear();
            unavailable = false;
        }

        @Override
        public java.util.Optional<org.forafdate.msauth.directory.StaffAccount> findStaff(String username) {
            String group = groups.get(username);
            return group == null ? java.util.Optional.empty()
                    : java.util.Optional.of(new org.forafdate.msauth.directory.StaffAccount(
                            username, username, Set.of(group), !disabled.contains(username)));
        }

        @Override
        public java.util.Optional<String> usernameOfMember(String memberDn) {
            return java.util.Optional.empty();
        }

        @Override
        public java.util.List<org.forafdate.msauth.directory.StaffAccount> listStaff(
                String administrator, String password, java.util.Collection<String> groups) {
            throw new UnsupportedOperationException("Not used by the staff sign-in tests");
        }

        @Override
        public void setEnabled(String administrator, String password, String username, boolean enabled) {
            throw new UnsupportedOperationException("Not used by the staff sign-in tests");
        }

        @Override
        public DirectoryIdentity authenticate(String username, String password) {
            if (unavailable) {
                throw new DirectoryAuthenticationException(DirectoryAuthenticationException.Reason.UNAVAILABLE);
            }
            String key = username.toLowerCase();
            if (!groups.containsKey(key) || !PASSWORD.equals(password)) {
                throw new DirectoryAuthenticationException(DirectoryAuthenticationException.Reason.INVALID_CREDENTIALS);
            }
            if (disabled.contains(key)) {
                throw new DirectoryAuthenticationException(DirectoryAuthenticationException.Reason.ACCOUNT_DISABLED);
            }
            String group = groups.get(key);
            return new DirectoryIdentity(username, group.isEmpty() ? Set.of() : Set.of(group));
        }
    }

    @AfterEach
    void resetDirectory() {
        DIRECTORY.reset();
    }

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
    private UserRepository userRepository;

    @Autowired
    private AuthSessionRepository authSessionRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private SessionTokenGenerator tokenGenerator;

    @Autowired
    private JwtDecoder jwtDecoder;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @ParameterizedTest
    @MethodSource("staffRoles")
    void signsInStaffRoleAndPersistsHashedSession(Role role) throws Exception {
        String username = "staff.signin." + role.name().toLowerCase();
        saveUser(username, role, AccountStatus.ACTIVE);

        MvcResult result = postLogin(username, PASSWORD)
                .andExpect(status().isOk())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertFalse(body.has("token"));
        String cookie = result.getResponse().getHeader("Set-Cookie");
        String token = extractTokenFromCookie(cookie);
        
        assertFalse(body.has("name"));
        assertEquals(username, body.get("username").asText());
        assertEquals(role.name(), body.get("role").asText());
        assertFalse(body.get("id").asText().isBlank());
        assertFalse(token.isBlank());

        String hash = tokenGenerator.hash(token);
        assertEquals(64, hash.length());
        assertNotEquals(token, hash);
        AuthSessionEntity session = authSessionRepository.findByTokenHash(hash).orElseThrow();
        assertEquals(hash, session.getTokenHash());
        assertEquals(username, session.getUser().getUsername());
        assertNull(session.getRevokedAt());
        assertTrue(session.getExpiresAt().isAfter(OffsetDateTime.now().plusMinutes(1439)));

        Jwt jwt = jwtDecoder.decode(token);
        assertEquals("RS256", jwt.getHeaders().get("alg"));
        assertEquals(TestJwtKeys.KEY_ID, jwt.getHeaders().get("kid"));
        assertEquals(TestJwtKeys.ISSUER, jwt.getClaimAsString("iss"));
        assertTrue(jwt.getAudience().contains(TestJwtKeys.AUDIENCE));
        assertTrue(jwt.getExpiresAt().isAfter(OffsetDateTime.now().plusMinutes(1439).toInstant()));
        assertEquals(session.getUser().getId().toString(), jwt.getSubject());
        assertEquals(jwt.getSubject(), body.get("id").asText());
        assertEquals(session.getId().toString(), jwt.getId());
        assertEquals(username, jwt.getClaimAsString("username"));
        assertEquals(role.name(), jwt.getClaimAsString("role"));
    }

    @Test
    void rejectsPatientAccountOnStaffLogin() throws Exception {
        saveUser("staff.login.patient", Role.PATIENT, AccountStatus.ACTIVE);
        DIRECTORY.add("staff.login.patient", "FORAF-Receptionists");
        assertError(
                postLogin("staff.login.patient", PASSWORD),
                403,
                "ACCOUNT_TYPE_FORBIDDEN",
                null
        );
    }

    @Test
    void rejectsUnknownUsername() throws Exception {
        assertError(
                postLogin("unknown.staff", PASSWORD),
                422,
                "INVALID_CREDENTIALS",
                null
        );
    }

    @Test
    void rejectsWrongPassword() throws Exception {
        saveUser("wrong.password.staff", Role.RECEPTIONIST, AccountStatus.ACTIVE);
        assertError(
                postLogin("wrong.password.staff", "Wrong password 42"),
                422,
                "INVALID_CREDENTIALS",
                null
        );
    }

    @ParameterizedTest
    @MethodSource("nonActiveAccounts")
    void rejectsInactiveAndDisabledAccounts(AccountStatus status, String code, String username) throws Exception {
        saveUser(username, Role.RECEPTIONIST, status);
        assertError(postLogin(username, PASSWORD), 403, code, null);
    }

    @Test
    void createsTheLinkRowOnTheFirstSignInWithoutStoringAPassword() throws Exception {
        DIRECTORY.add("first.signin.staff", "FORAF-Specialists");

        MvcResult result = postLogin("first.signin.staff", PASSWORD).andExpect(status().isOk()).andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(Role.OPHTHALMOLOGIST.name(), body.get("role").asText());
        UserEntity user = userRepository.findByUsername("first.signin.staff").orElseThrow();
        assertEquals(user.getId().toString(), body.get("id").asText());
        assertNull(user.getPasswordHash());
    }

    @Test
    void keepsTheAccountIdAndDropsTheOldHashWhenAnExistingStaffMemberSignsIn() throws Exception {
        UserEntity existing = userRepository.saveAndFlush(new UserEntity(
                UUID.randomUUID(), "linked.staff", passwordEncoder.encode(PASSWORD),
                Role.RECEPTIONIST, AccountStatus.ACTIVE));
        DIRECTORY.add("linked.staff", "FORAF-Administrators");

        MvcResult result = postLogin("linked.staff", PASSWORD).andExpect(status().isOk()).andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(existing.getId().toString(), body.get("id").asText());
        assertEquals(Role.ADMINISTRATOR.name(), body.get("role").asText());
        UserEntity linked = userRepository.findById(existing.getId()).orElseThrow();
        assertNull(linked.getPasswordHash());
        assertEquals(Role.ADMINISTRATOR, linked.getRole());
    }

    @Test
    void rejectsADirectoryAccountOutsideTheStaffGroups() throws Exception {
        DIRECTORY.add("outside.groups", "");
        assertError(postLogin("outside.groups", PASSWORD), 403, "ACCOUNT_TYPE_FORBIDDEN", null);
    }

    @Test
    void rejectsAccountsThatTheDirectoryHasDisabled() throws Exception {
        DIRECTORY.add("directory.disabled", "FORAF-Receptionists");
        DIRECTORY.disable("directory.disabled");
        assertError(postLogin("directory.disabled", PASSWORD), 403, "ACCOUNT_DISABLED", null);
    }

    @Test
    void reportsTheDirectoryAsUnavailable() throws Exception {
        DIRECTORY.add("directory.down", "FORAF-Receptionists");
        DIRECTORY.unavailable = true;
        mockMvc.perform(post(LOGIN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Session-Request", "1")
                        .content("{\"username\":\"directory.down\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DIRECTORY_UNAVAILABLE"));
    }

    @Test
    void rejectsMissingUsername() throws Exception {
        assertError(
                postLogin(null, PASSWORD),
                400,
                "REQUIRED",
                "username"
        );
    }

    @Test
    void rejectsMissingPassword() throws Exception {
        assertError(
                postLogin("staff.login.missing.password", null),
                400,
                "REQUIRED",
                "password"
        );
    }

    @Test
    void rejectsMalformedJson() throws Exception {
        mockMvc.perform(post(LOGIN_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Session-Request", "1")
                        .content("{ not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @ParameterizedTest
    @MethodSource("staffRoles")
    void returnsTheAccountIdOfTheSignedInStaffMember(Role role) throws Exception {
        String username = "staff.me." + role.name().toLowerCase();
        saveUser(username, role, AccountStatus.ACTIVE);
        String token = signInAndGetToken(username);
        String accountId = jwtDecoder.decode(token).getSubject();

        MvcResult withCookie = mockMvc.perform(get(ME_PATH).cookie(new jakarta.servlet.http.Cookie("foraf_session", token)))
                .andExpect(status().isOk())
                .andReturn();
        MvcResult withBearer = mockMvc.perform(get(ME_PATH).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        for (MvcResult result : new MvcResult[] {withCookie, withBearer}) {
            JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
            assertEquals(accountId, body.get("id").asText());
            assertFalse(body.has("name"));
            assertEquals(username, body.get("username").asText());
            assertEquals(role.name(), body.get("role").asText());
            assertFalse(body.has("token"));
            assertFalse(body.has("passwordHash"));
        }
    }

    @Test
    void rejectsTheStaffIdentityLookupWithoutASession() throws Exception {
        mockMvc.perform(get(ME_PATH)).andExpect(status().isUnauthorized());
    }

    @Test
    void revokedStaffTokenLosesAccessToProtectedRoute() throws Exception {
        String username = "staff.logout";
        saveUser(username, Role.ADMINISTRATOR, AccountStatus.ACTIVE);
        String token = signInAndGetToken(username);

        postLogout("Bearer " + token)
                .andExpect(status().isNoContent());

        AuthSessionEntity session = authSessionRepository.findByTokenHash(tokenGenerator.hash(token)).orElseThrow();
        assertNotNull(session.getRevokedAt());

        assertError(
                postLogout("Bearer " + token),
                401,
                "SESSION_INVALID",
                null
        );
    }

    private void saveUser(String username, Role role, AccountStatus status) {
        if (role != Role.PATIENT) {
            DIRECTORY.add(username, groupOf(role));
        }
        userRepository.saveAndFlush(new UserEntity(
                UUID.randomUUID(),
                username,
                role == Role.PATIENT ? passwordEncoder.encode(PASSWORD) : null,
                role,
                status
        ));
    }

    private static String groupOf(Role role) {
        return switch (role) {
            case ADMINISTRATOR -> "FORAF-Administrators";
            case RECEPTIONIST -> "FORAF-Receptionists";
            case OPHTHALMOLOGIST -> "FORAF-Specialists";
            case PATIENT -> throw new IllegalArgumentException("Patients are not in the directory");
        };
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

    private String signInAndGetToken(String username) throws Exception {
        MvcResult result = postLogin(username, PASSWORD)
                .andExpect(status().isOk())
                .andReturn();
        return extractTokenFromCookie(result.getResponse().getHeader("Set-Cookie"));
    }

    private org.springframework.test.web.servlet.ResultActions postLogin(String username, String password) throws Exception {
        Map<String, String> payload = new LinkedHashMap<>();
        putIfPresent(payload, "username", username);
        putIfPresent(payload, "password", password);
        return mockMvc.perform(post(LOGIN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Session-Request", "1")
                .content(toJson(payload)));
    }

    private org.springframework.test.web.servlet.ResultActions postLogout(String authorization) throws Exception {
        return mockMvc.perform(post("/api/auth/logout")
                .header("Authorization", authorization));
    }

    private String toJson(Map<String, String> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static void putIfPresent(Map<String, String> payload, String key, String value) {
        if (value != null) {
            payload.put(key, value);
        }
    }

    private void assertError(org.springframework.test.web.servlet.ResultActions resultActions, int status, String code, String field)
            throws Exception {
        MvcResult result = resultActions.andExpect(status().is4xxClientError()).andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(code, body.get("code").asText());
        if (field == null) {
            assertFalse(body.has("field"));
        } else {
            assertEquals(field, body.get("field").asText());
        }
    }

    private static Stream<Arguments> staffRoles() {
        return Stream.of(
                Arguments.of(Role.ADMINISTRATOR),
                Arguments.of(Role.RECEPTIONIST),
                Arguments.of(Role.OPHTHALMOLOGIST)
        );
    }

    private static Stream<Arguments> nonActiveAccounts() {
        return Stream.of(
                Arguments.of(AccountStatus.INACTIVE, "ACCOUNT_INACTIVE", "inactive.staff"),
                Arguments.of(AccountStatus.DISABLED, "ACCOUNT_DISABLED", "disabled.staff")
        );
    }
}