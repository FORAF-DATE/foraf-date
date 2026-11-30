package org.forafdate.mspatients;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;
import org.forafdate.mspatients.model.PatientProfile;
import org.forafdate.mspatients.repository.PatientProfileRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "server.port=0")
@AutoConfigureMockMvc
@Testcontainers
class MsPatientsApplicationTest {

    private static final HttpServer AUTH = startAuthServer();
    private static final UUID AUTH_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID CREATION_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID OTHER_CREATION_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID ISOLATION_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID EDIT_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID ROLLBACK_ACCOUNT_ID = UUID.randomUUID();
    private static final String PROFILE_REQUEST = """
            {"fullName":"  María-José O'Neill  ","identificationNumber":"0100000017",
             "birthDate":"1995-05-10","mobileNumber":"0900000000","contactEmail":"ana@gmail.com","address":"  Quito  "}
            """;
    private static final String INSERT_PROFILE = """
            INSERT INTO patient_profiles (id, auth_account_id, full_name, identification_number,
                                          birth_date, whatsapp_number)
            VALUES (?, ?, ?, ?, ?, ?)
            """;
    private static final LocalDate BIRTH_DATE = LocalDate.of(1995, 5, 10);
    private static final String WHATSAPP = "+593900000000";

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine").withDatabaseName("ms_patients");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("patients.auth.base-url", () -> "http://127.0.0.1:" + AUTH.getAddress().getPort());
        registry.add("patients.auth.service-key", () -> "local-contract-test");
    }

    @AfterAll
    static void stopAuthServer() {
        AUTH.stop(0);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PatientProfileRepository profiles;

    @Test
    void resolvesOnlyTheProfileForTheValidatedAccount() throws Exception {
        insertProfile(AUTH_ACCOUNT_ID, "0100000058", BIRTH_DATE, WHATSAPP);
        insertProfile(ISOLATION_ACCOUNT_ID, "0100000033", BIRTH_DATE, WHATSAPP);

        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer patient"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identificationNumber").value("0100000058"))
                .andExpect(jsonPath("$.birthDate").value(BIRTH_DATE.toString()))
                .andExpect(jsonPath("$.mobileNumber").value("0900000000"));

        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer second-patient"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identificationNumber").value("0100000033"));

        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer absent-profile"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROFILE_NOT_FOUND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalid", "revoked"})
    void rejectsSessionsWithoutAValidatedPatientAccount(String token) throws Exception {
        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void rejectsMissingTokenAndFailsClosedOnUpstreamErrors() throws Exception {
        mockMvc.perform(get("/api/patients/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer unavailable"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
    }

    @Test
    void createsProfileAndOnePendingWelcomeAndReportsBothDuplicateConflicts() throws Exception {
        create("create", PROFILE_REQUEST)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/patients/me"))
                .andExpect(jsonPath("$.fullName").value("María-José O'Neill"))
                .andExpect(jsonPath("$.welcomeStatus").value("PENDING"))
                .andExpect(jsonPath("$.identificationNumber").doesNotExist());

        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer create"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mobileNumber").value("0900000000"))
                .andExpect(jsonPath("$.address").value("Quito"));

        create("create", PROFILE_REQUEST)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROFILE_EXISTS"));
        create("other-create", PROFILE_REQUEST)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ID_ALREADY_USED"))
                .andExpect(jsonPath("$.field").value("identificationNumber"));

        UUID profileId = jdbc.queryForObject(
                "SELECT id FROM patient_profiles WHERE auth_account_id = ?", UUID.class, CREATION_ACCOUNT_ID);
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM outbox
                JOIN patient_profiles ON patient_profiles.id = outbox.patient_profile_id
                WHERE auth_account_id = ? AND event_type = 'PATIENT_PROFILE_COMPLETED' AND status = 'PENDING'
                  AND payload = jsonb_build_object('fullName', full_name, 'contactEmail', 'ana@gmail.com')
                """, Integer.class, CREATION_ACCOUNT_ID));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM outbox
                WHERE patient_profile_id = ? AND event_type = 'PATIENT_PROFILE_COMPLETED'
                """, Integer.class, profileId));
        assertThrows(DuplicateKeyException.class, () -> jdbc.update("""
                INSERT INTO outbox (event_id, patient_profile_id, event_type, payload)
                VALUES (?, ?, 'PATIENT_PROFILE_COMPLETED', '{}'::jsonb)
                """, UUID.randomUUID(), profileId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE patient_profile_id = ?",
                Integer.class, profileId));
    }

    @Test
    void rollsBackProfileInsertWhenWelcomeEventInsertFails() {
        UUID profileId = UUID.randomUUID();
        PatientProfile profile = new PatientProfile(profileId, "Rollback Test", "0100000041",
                LocalDate.of(1990, 1, 1), WHATSAPP, "rollback@gmail.com", null);
        try {
            jdbc.execute("""
                    CREATE OR REPLACE FUNCTION reject_test_outbox_insert()
                    RETURNS trigger
                    LANGUAGE plpgsql
                    AS $$
                    BEGIN
                        RAISE EXCEPTION 'forced outbox insert failure';
                    END;
                    $$
                    """);
            jdbc.execute("""
                    CREATE TRIGGER reject_test_outbox_insert
                    BEFORE INSERT ON outbox
                    FOR EACH ROW EXECUTE FUNCTION reject_test_outbox_insert()
                    """);
            assertThrows(DataAccessException.class,
                    () -> profiles.insertWithWelcomeEvent(ROLLBACK_ACCOUNT_ID, profile));
            assertEquals(0, jdbc.queryForObject(
                    "SELECT count(*) FROM patient_profiles WHERE auth_account_id = ?",
                    Integer.class, ROLLBACK_ACCOUNT_ID));
            assertEquals(0, jdbc.queryForObject(
                    "SELECT count(*) FROM outbox WHERE patient_profile_id = ?",
                    Integer.class, profileId));
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS reject_test_outbox_insert ON outbox");
            jdbc.execute("DROP FUNCTION IF EXISTS reject_test_outbox_insert()");
        }
    }

    @Test
    void rejectsInvalidFieldsAndUnavailableOrForbiddenSessions() throws Exception {
        create("other-create", PROFILE_REQUEST.replace("0900000000", "0800000000"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value("mobileNumber"));
        create("other-create", PROFILE_REQUEST.replace("1995-05-10", "1995-02-30"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("birthDate"));
        create("other-create", PROFILE_REQUEST.replace("0100000017", "0100000018"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("identificationNumber"));
        create("other-create", PROFILE_REQUEST.replace("\"0100000017\"", "100000017"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value("identificationNumber"));
        create("other-create", PROFILE_REQUEST.replace("  María-José O'Neill  ", " "))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REQUIRED"))
                .andExpect(jsonPath("$.field").value("fullName"));
        create("other-create", PROFILE_REQUEST.replace("\"contactEmail\":\"ana@gmail.com\",", ""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REQUIRED"))
                .andExpect(jsonPath("$.field").value("contactEmail"));
        create("other-create", PROFILE_REQUEST.replace("ana@gmail.com", "ana@example.com"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("contactEmail"));
        create("other-create", PROFILE_REQUEST.replace("\"address\"", "\"accountId\""))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        create("staff", PROFILE_REQUEST)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        create("revoked", PROFILE_REQUEST)
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        create("unavailable", PROFILE_REQUEST)
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
    }

    private ResultActions create(String token, String payload) throws Exception {
        return mockMvc.perform(post("/api/patients").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(payload));
    }

    @Test
    void editsOnlySubmittedContactFieldsAndKeepsTheFirstWelcomeSnapshot() throws Exception {
        create("edit", PROFILE_REQUEST.replace("0100000017", "0100000025"))
                .andExpect(status().isCreated());
        jdbc.update("UPDATE patient_profiles SET updated_at = created_at - INTERVAL '1 minute' WHERE auth_account_id = ?",
                EDIT_ACCOUNT_ID);

        edit("edit", """
                {"mobileNumber":"0981234567","contactEmail":"new@gmail.com"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mobileNumber").value("0981234567"))
                .andExpect(jsonPath("$.contactEmail").value("new@gmail.com"))
                .andExpect(jsonPath("$.address").value("Quito"));
        edit("edit", """
                {"mobileNumber":"0981234567","contactEmail":"new@example.com"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value("contactEmail"));
        edit("edit", """
                {"contactEmail":null,"address":"  Cuenca  "}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mobileNumber").value("0981234567"))
                .andExpect(jsonPath("$.contactEmail").isEmpty())
                .andExpect(jsonPath("$.address").value("Cuenca"));
        edit("edit", """
                {"address":null}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.address").isEmpty());

        edit("edit", """
                {"mobileNumber":"0900000000","contactEmail":"invalid email"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value("contactEmail"));

        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer edit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("María-José O'Neill"))
                .andExpect(jsonPath("$.identificationNumber").value("0100000025"))
                .andExpect(jsonPath("$.birthDate").value("1995-05-10"))
                .andExpect(jsonPath("$.mobileNumber").value("0981234567"));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM outbox
                JOIN patient_profiles ON patient_profiles.id = outbox.patient_profile_id
                WHERE auth_account_id = ? AND payload->>'whatsappNumber' IS NULL
                  AND payload = jsonb_build_object('fullName', full_name, 'contactEmail', 'ana@gmail.com')
                  AND updated_at >= patient_profiles.created_at
                """, Integer.class, EDIT_ACCOUNT_ID));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fullName", "birthDate", "identificationNumber", "accountId"})
    void rejectsReadOnlyProfileFields(String field) throws Exception {
        edit("edit", "{\"%s\":null}".formatted(field))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("READ_ONLY_FIELD"))
                .andExpect(jsonPath("$.field").value(field));
    }

    @Test
    void distinguishesMissingProfileFromRevokedSessionAndRejectsInvalidPatches() throws Exception {
        String change = "{\"address\":\"Cuenca\"}";
        edit("absent-profile", change)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PROFILE_NOT_FOUND"));
        edit("revoked", change)
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        edit("edit", "{}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EMPTY_PATCH"));
        edit("edit", "{\"unknownField\":true}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("unknownField"));
        edit("edit", "{\"mobileNumber\":null}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("mobileNumber"));
        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer edit")
                        .param("accountId", OTHER_CREATION_ACCOUNT_ID.toString()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private ResultActions edit(String token, String payload) throws Exception {
        return mockMvc.perform(patch("/api/patients/me").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(payload));
    }

    private static HttpServer startAuthServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/internal/auth/patient-session", exchange -> {
                try (exchange) {
                    if (!"local-contract-test".equals(exchange.getRequestHeaders().getFirst("X-Patients-Service-Key"))) {
                        exchange.sendResponseHeaders(403, -1);
                        return;
                    }
                    String authorization = exchange.getRequestHeaders().getFirst("Authorization");
                    switch (authorization) {
                        case "Bearer invalid", "Bearer revoked" -> exchange.sendResponseHeaders(401, -1);
                        case "Bearer unavailable" -> exchange.sendResponseHeaders(500, -1);
                        default -> {
                            UUID accountId = switch (authorization) {
                                case "Bearer absent-profile" -> UUID.randomUUID();
                                case "Bearer create" -> CREATION_ACCOUNT_ID;
                                case "Bearer other-create" -> OTHER_CREATION_ACCOUNT_ID;
                                case "Bearer second-patient" -> ISOLATION_ACCOUNT_ID;
                                case "Bearer edit" -> EDIT_ACCOUNT_ID;
                                case "Bearer rollback" -> ROLLBACK_ACCOUNT_ID;
                                default -> AUTH_ACCOUNT_ID;
                            };
                            String role = "Bearer staff".equals(authorization) ? "RECEPTIONIST" : "PATIENT";
                            byte[] body = ("{\"accountId\":\"%s\",\"role\":\"%s\"}".formatted(accountId, role))
                                    .getBytes(StandardCharsets.UTF_8);
                            exchange.getResponseHeaders().set("Content-Type", "application/json");
                            exchange.sendResponseHeaders(200, body.length);
                            exchange.getResponseBody().write(body);
                        }
                    }
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException("Could not start Auth test server", exception);
        }
    }

    @Test
    void healthReportsPostgresUpThroughSpringMvc() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.db.status").value("UP"))
                .andExpect(jsonPath("$.components.db.details").doesNotExist());

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.db.status").value("UP"));

        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.db").doesNotExist());
    }

    @Test
    void migratesProfileWithOptionalFieldsOmittedAndEnforcesUniqueness() {
        UUID accountId = UUID.randomUUID();
        String cedula = "0100000082";
        insertProfile(accountId, cedula, BIRTH_DATE, WHATSAPP);

        assertEquals(cedula, jdbc.queryForObject("""
                SELECT identification_number FROM patient_profiles
                WHERE auth_account_id = ? AND contact_email IS NULL AND address IS NULL
                  AND created_at IS NOT NULL AND updated_at IS NOT NULL
                """, String.class, accountId));
        assertThrows(DuplicateKeyException.class,
                () -> insertProfile(accountId, "0100000090", BIRTH_DATE, WHATSAPP));
        assertThrows(DuplicateKeyException.class,
                () -> insertProfile(UUID.randomUUID(), cedula, BIRTH_DATE, WHATSAPP));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE patient_profiles SET identification_number = ? WHERE auth_account_id = ?",
                        "0100000090", accountId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0100000083", "010000008", "A100000082", "0000000000"})
    void rejectsInvalidCedula(String cedula) {
        assertThrows(DataIntegrityViolationException.class,
                () -> insertProfile(UUID.randomUUID(), cedula, BIRTH_DATE, WHATSAPP));
    }

    @Test
    void acceptsConsularCedulaAndRequiresNormalizedWhatsAppAndBirthDate() {
        String cedula = "3040040382";
        assertThrows(DataIntegrityViolationException.class,
                () -> insertProfile(UUID.randomUUID(), cedula, BIRTH_DATE, "0900000000"));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertProfile(UUID.randomUUID(), cedula, null, WHATSAPP));
        assertThrows(DataIntegrityViolationException.class,
                () -> insertProfile(UUID.randomUUID(), cedula, LocalDate.of(2999, 1, 1), WHATSAPP));
        assertEquals(1, insertProfile(UUID.randomUUID(), cedula, BIRTH_DATE, WHATSAPP));
    }

    private int insertProfile(UUID accountId, String cedula, LocalDate birthDate, String whatsapp) {
        return jdbc.update(INSERT_PROFILE, UUID.randomUUID(), accountId, "María-José O'Neill",
                cedula, birthDate, whatsapp);
    }
}
