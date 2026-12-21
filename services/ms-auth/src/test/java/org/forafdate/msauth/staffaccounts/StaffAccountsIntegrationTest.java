package org.forafdate.msauth.staffaccounts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.directory.DirectoryAuthenticationException.Reason;
import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.DirectoryIdentity;
import org.forafdate.msauth.directory.StaffAccount;
import org.forafdate.msauth.testsupport.TestJwtKeys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class StaffAccountsIntegrationTest {

    private static final String PASSWORD = "Example password 42";
    private static final String NOTICE_SECRET = "Internal notice secret 42";
    private static final FakeDirectory DIRECTORY = new FakeDirectory();

    @TestConfiguration
    static class DirectoryConfig {

        @Bean
        @Primary
        DirectoryClient directoryClient() {
            return DIRECTORY;
        }
    }

    /** In-memory stand-in for the directory: every account shares the test password. */
    private static final class FakeDirectory implements DirectoryClient {

        private final Map<String, String> groups = new ConcurrentHashMap<>();
        private final Set<String> disabled = ConcurrentHashMap.newKeySet();

        void add(String username, String group) {
            groups.put(username, group);
        }

        void reset() {
            groups.clear();
            disabled.clear();
        }

        @Override
        public DirectoryIdentity authenticate(String username, String password) {
            check(username, password);
            if (disabled.contains(username)) {
                throw new DirectoryAuthenticationException(Reason.ACCOUNT_DISABLED);
            }
            return new DirectoryIdentity(username, Set.of(groups.get(username)));
        }

        @Override
        public List<StaffAccount> listStaff(String administrator, String password, Collection<String> wanted) {
            check(administrator, password);
            List<StaffAccount> accounts = new ArrayList<>();
            groups.forEach((username, group) -> {
                if (wanted.contains(group) || group.equals("FORAF-Administrators")) {
                    accounts.add(new StaffAccount(username, username, Set.of(group), !disabled.contains(username)));
                }
            });
            return accounts;
        }

        @Override
        public void setEnabled(String administrator, String password, String username, boolean enabled) {
            check(administrator, password);
            if (enabled) {
                disabled.remove(username);
            } else {
                disabled.add(username);
            }
        }

        @Override
        public Optional<StaffAccount> findStaff(String username) {
            String group = groups.get(username);
            return group == null ? Optional.empty()
                    : Optional.of(new StaffAccount(username, username, Set.of(group), !disabled.contains(username)));
        }

        @Override
        public Optional<String> usernameOfMember(String memberDn) {
            String username = memberDn.replaceFirst("^uid=([^,]+),.*$", "$1");
            return groups.containsKey(username) ? Optional.of(username) : Optional.empty();
        }

        private void check(String username, String password) {
            if (!groups.containsKey(username) || !PASSWORD.equals(password)) {
                throw new DirectoryAuthenticationException(Reason.INVALID_CREDENTIALS);
            }
        }
    }

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        // Short, so the stream tests do not wait for the production interval.
        registry.add("auth.session.stream.check-interval", () -> "100ms");
        registry.add("auth.internal.shared-secret", () -> NOTICE_SECRET);
        TestJwtKeys.register(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void seedDirectory() {
        DIRECTORY.add("accounts.admin", "FORAF-Administrators");
        DIRECTORY.add("accounts.receptionist", "FORAF-Receptionists");
        DIRECTORY.add("accounts.specialist", "FORAF-Specialists");
    }

    @AfterEach
    void resetDirectory() {
        DIRECTORY.reset();
    }

    @Test
    void anAdministratorListsTheStaffWithoutAdministrators() throws Exception {
        Cookie session = signIn("accounts.admin");

        list(session, PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].username").value("accounts.receptionist"))
                .andExpect(jsonPath("$[0].role").value("RECEPTIONIST"))
                .andExpect(jsonPath("$[0].enabled").value(true))
                .andExpect(jsonPath("$[1].username").value("accounts.specialist"))
                .andExpect(jsonPath("$[1].role").value("OPHTHALMOLOGIST"));
    }

    @Test
    void disablingAnAccountClosesItsSessionAndBlocksTheNextSignIn() throws Exception {
        Cookie administrator = signIn("accounts.admin");
        Cookie specialist = signIn("accounts.specialist");
        mockMvc.perform(get("/api/auth/staff/me").cookie(specialist)).andExpect(status().isOk());

        change(administrator, "accounts.specialist", "disable", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        mockMvc.perform(get("/api/auth/staff/me").cookie(specialist))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_INVALID"));
        login("accounts.specialist")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
        list(administrator, PASSWORD).andExpect(jsonPath("$[1].enabled").value(false));
    }

    @Test
    void enablingTheAccountLetsThePersonSignInAgain() throws Exception {
        Cookie administrator = signIn("accounts.admin");
        change(administrator, "accounts.receptionist", "disable", PASSWORD).andExpect(status().isOk());

        change(administrator, "accounts.receptionist", "enable", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));

        login("accounts.receptionist").andExpect(status().isOk());
    }

    @Test
    void aWrongPasswordChangesNothing() throws Exception {
        Cookie administrator = signIn("accounts.admin");

        change(administrator, "accounts.specialist", "disable", "Wrong password 42")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.field").value("password"));

        login("accounts.specialist").andExpect(status().isOk());
    }

    @Test
    void anyoneWhoIsNotAnAdministratorIsRefused() throws Exception {
        Cookie receptionist = signIn("accounts.receptionist");

        list(receptionist, PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_FORBIDDEN"));
        change(receptionist, "accounts.specialist", "disable", PASSWORD).andExpect(status().isForbidden());
        login("accounts.specialist").andExpect(status().isOk());
    }

    @Test
    void theAdministratorCannotBeDisabledNorCanAnUnknownAccount() throws Exception {
        Cookie administrator = signIn("accounts.admin");

        change(administrator, "accounts.admin", "disable", PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STAFF_PROTECTED"));
        change(administrator, "nobody", "disable", PASSWORD)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("STAFF_NOT_FOUND"));
    }

    @Test
    void requiresASessionAndThePasswordInTheRequest() throws Exception {
        mockMvc.perform(post("/api/auth/staff/accounts/list").header("X-Session-Request", "1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
        Cookie administrator = signIn("accounts.admin");
        mockMvc.perform(post("/api/auth/staff/accounts/list").cookie(administrator).header("X-Session-Request", "1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUIRED"));
        mockMvc.perform(post("/api/auth/staff/accounts/list").cookie(administrator)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void theSessionStreamIsOnlyForAValidStaffSession() throws Exception {
        mockMvc.perform(get("/api/auth/staff/session/stream").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized());
        Cookie specialist = signIn("accounts.specialist");
        change(signIn("accounts.admin"), "accounts.specialist", "disable", PASSWORD).andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/staff/session/stream").cookie(specialist).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aValidSessionKeepsItsStreamOpenWithoutAnyEvent() throws Exception {
        MvcResult stream = mockMvc.perform(get("/api/auth/staff/session/stream").cookie(signIn("accounts.specialist"))
                .accept(MediaType.TEXT_EVENT_STREAM)).andExpect(request().asyncStarted()).andReturn();

        Thread.sleep(Duration.ofSeconds(1));

        assertFalse(stream.getResponse().getContentAsString().contains("session-ended"));
    }

    @Test
    void disablingAnAccountEndsItsOpenStreamWithTheSessionEndedEvent() throws Exception {
        Cookie specialist = signIn("accounts.specialist");
        MvcResult stream = mockMvc.perform(get("/api/auth/staff/session/stream").cookie(specialist)
                .accept(MediaType.TEXT_EVENT_STREAM)).andExpect(request().asyncStarted()).andReturn();

        change(signIn("accounts.admin"), "accounts.specialist", "disable", PASSWORD).andExpect(status().isOk());

        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!stream.getResponse().getContentAsString().contains("event:session-ended")
                && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        String body = stream.getResponse().getContentAsString();
        assertTrue(body.contains("event:session-ended"), body);
        assertFalse(body.contains(specialist.getValue()), "the stream must not carry the session");
    }

    @Test
    void aDisabledAccountNoticeClosesOnlyThatAccountsSessionsAndItsStream() throws Exception {
        Cookie specialist = signIn("accounts.specialist");
        Cookie receptionist = signIn("accounts.receptionist");
        MvcResult stream = mockMvc.perform(get("/api/auth/staff/session/stream").cookie(specialist)
                .accept(MediaType.TEXT_EVENT_STREAM)).andExpect(request().asyncStarted()).andReturn();

        notice(NOTICE_SECRET, "{\"event\":\"ACCOUNT_DISABLED\",\"account\":\"Accounts.Specialist\"}")
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/staff/me").cookie(specialist)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/staff/me").cookie(receptionist)).andExpect(status().isOk());
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!stream.getResponse().getContentAsString().contains("event:session-ended")
                && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertTrue(stream.getResponse().getContentAsString().contains("event:session-ended"));
    }

    @Test
    void aDeletedAccountNoticeClosesItsSessions() throws Exception {
        Cookie receptionist = signIn("accounts.receptionist");

        notice(NOTICE_SECRET, "{\"event\":\"ACCOUNT_DELETED\",\"account\":\"accounts.receptionist\"}")
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/staff/me").cookie(receptionist)).andExpect(status().isUnauthorized());
    }

    @Test
    void aMemberRemovedFromARoleGroupLosesTheSessionsButAnyOtherGroupIsIgnored() throws Exception {
        Cookie receptionist = signIn("accounts.receptionist");
        String member = "\"memberDn\":\"uid=accounts.receptionist,ou=Users,dc=foraf,dc=local\"";

        notice(NOTICE_SECRET, "{\"event\":\"GROUP_MEMBER_REMOVED\",\"group\":\"Some-Other-Group\"," + member + "}")
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/staff/me").cookie(receptionist)).andExpect(status().isOk());

        notice(NOTICE_SECRET, "{\"event\":\"GROUP_MEMBER_REMOVED\",\"group\":\"FORAF-Receptionists\"," + member + "}")
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/staff/me").cookie(receptionist)).andExpect(status().isUnauthorized());
    }

    @Test
    void aNoticeOnlyClosesTheSessionsOpenedBeforeTheEventSoALateOneNeverEndsANewSession() throws Exception {
        Cookie specialist = signIn("accounts.specialist");
        String before = java.time.Instant.now().minusSeconds(3600).toString();
        String after = java.time.Instant.now().plusSeconds(3600).toString();

        notice(NOTICE_SECRET, "{\"event\":\"ACCOUNT_DISABLED\",\"account\":\"accounts.specialist\","
                + "\"occurredAt\":\"" + before + "\"}").andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/staff/me").cookie(specialist)).andExpect(status().isOk());

        notice(NOTICE_SECRET, "{\"event\":\"ACCOUNT_DISABLED\",\"account\":\"accounts.specialist\","
                + "\"occurredAt\":\"" + after + "\"}").andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/staff/me").cookie(specialist)).andExpect(status().isUnauthorized());
    }

    @Test
    void theNoticeEndpointRefusesAMissingOrWrongSecretAndMalformedNotices() throws Exception {
        Cookie specialist = signIn("accounts.specialist");
        String body = "{\"event\":\"ACCOUNT_DISABLED\",\"account\":\"accounts.specialist\"}";

        notice(null, body).andExpect(status().isUnauthorized());
        notice("Wrong secret", body).andExpect(status().isUnauthorized());
        notice(NOTICE_SECRET, "{\"event\":\"ACCOUNT_DISABLED\"}").andExpect(status().isBadRequest());
        notice(NOTICE_SECRET, "{\"event\":\"UNKNOWN\",\"account\":\"accounts.specialist\"}")
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/auth/staff/me").cookie(specialist)).andExpect(status().isOk());
    }

    private ResultActions notice(String secret, String body) throws Exception {
        var request = post("/internal/directory-notices").contentType(MediaType.APPLICATION_JSON).content(body);
        if (secret != null) {
            request.header("X-Internal-Secret", secret);
        }
        return mockMvc.perform(request);
    }

    private Cookie signIn(String username) throws Exception {
        String header = login(username).andExpect(status().isOk()).andReturn().getResponse().getHeader("Set-Cookie");
        assertTrue(header != null && header.startsWith("foraf_session="));
        String value = header.substring("foraf_session=".length(), header.indexOf(';'));
        assertEquals(false, value.isBlank());
        return new Cookie("foraf_session", value);
    }

    private ResultActions login(String username) throws Exception {
        return mockMvc.perform(post("/api/auth/staff/login").header("X-Session-Request", "1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}"));
    }

    private ResultActions list(Cookie session, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/staff/accounts/list").cookie(session).header("X-Session-Request", "1")
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + password + "\"}"));
    }

    private ResultActions change(Cookie session, String username, String action, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/staff/accounts/" + username + "/" + action).cookie(session)
                .header("X-Session-Request", "1")
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + password + "\"}"));
    }
}
