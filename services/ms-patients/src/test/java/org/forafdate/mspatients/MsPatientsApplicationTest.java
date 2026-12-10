package org.forafdate.mspatients;

import java.time.LocalDate;
import java.util.UUID;
import jakarta.servlet.http.Cookie;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.forafdate.mspatients.service.PatientSessionStatus;
import org.forafdate.mspatients.model.PatientProfile;
import org.forafdate.mspatients.repository.PatientProfileRepository;
import org.forafdate.mspatients.testsupport.TestJwtKeys;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
import static org.mockito.Mockito.doThrow;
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

    @MockitoBean
    private PatientSessionStatus sessionStatus;

    private static final UUID AUTH_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID CREATION_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID OTHER_CREATION_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID ISOLATION_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID EDIT_ACCOUNT_ID = UUID.randomUUID();
    private static final UUID ROLLBACK_ACCOUNT_ID = UUID.randomUUID();
    private static final String AUTH_TOKEN = TestJwtKeys.token(AUTH_ACCOUNT_ID, "PATIENT");
    private static final String TAMPERED_TOKEN = TestJwtKeys.tamperedSignature(AUTH_TOKEN);
    private static final String CREATION_TOKEN = TestJwtKeys.token(CREATION_ACCOUNT_ID, "PATIENT");
    private static final String OTHER_CREATION_TOKEN = TestJwtKeys.token(OTHER_CREATION_ACCOUNT_ID, "PATIENT");
    private static final String ISOLATION_TOKEN = TestJwtKeys.token(ISOLATION_ACCOUNT_ID, "PATIENT");
    private static final String EDIT_TOKEN = TestJwtKeys.token(EDIT_ACCOUNT_ID, "PATIENT");
    private static final String ABSENT_PROFILE_TOKEN = TestJwtKeys.token(UUID.randomUUID(), "PATIENT");
    private static final String STAFF_TOKEN = TestJwtKeys.token(UUID.randomUUID(), "RECEPTIONIST");
    private static final String EXPIRED_TOKEN = TestJwtKeys.expiredToken(UUID.randomUUID());
    private static final String INVALID_SIGNATURE_TOKEN = TestJwtKeys.tokenSignedWithAnotherKey(UUID.randomUUID());
    private static final String WRONG_ISSUER_TOKEN = TestJwtKeys.wrongIssuerToken();
    private static final String WRONG_AUDIENCE_TOKEN = TestJwtKeys.wrongAudienceToken();
    private static final String WRONG_KEY_ID_TOKEN = TestJwtKeys.wrongKeyIdToken();
    private static final String NON_UUID_SUBJECT_TOKEN = TestJwtKeys.nonUuidSubjectToken();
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
        TestJwtKeys.register(registry);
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

        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer " + AUTH_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identificationNumber").value("0100000058"))
                .andExpect(jsonPath("$.birthDate").value(BIRTH_DATE.toString()))
                .andExpect(jsonPath("$.mobileNumber").value("0900000000"));

        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer " + ISOLATION_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identificationNumber").value("0100000033"));

        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer " + ABSENT_PROFILE_TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROFILE_NOT_FOUND"));
    }

    @Test
    void rejectsInvalidTokensWithoutAValidatedPatientAccount() throws Exception {
        for (String token : new String[] {EXPIRED_TOKEN, TAMPERED_TOKEN, INVALID_SIGNATURE_TOKEN,
                WRONG_ISSUER_TOKEN, WRONG_AUDIENCE_TOKEN, WRONG_KEY_ID_TOKEN, NON_UUID_SUBJECT_TOKEN,
                TestJwtKeys.MALFORMED_TOKEN}) {
            mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
    }

    @Test
    void rejectsMissingToken() throws Exception {
        mockMvc.perform(get("/api/patients/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void checksCookieSessionWithAuthAndRejectsWritesWithoutCsrfHeader() throws Exception {
        Cookie cookie = new Cookie("foraf_session", ABSENT_PROFILE_TOKEN);
        mockMvc.perform(post("/api/patients").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                        .content(PROFILE_REQUEST))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/patients/me").cookie(cookie))
                .andExpect(status().isNotFound());

        doThrow(new ProfileRequestException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED"))
                .when(sessionStatus).requireActive("Bearer " + ABSENT_PROFILE_TOKEN);
        mockMvc.perform(get("/api/patients/me").cookie(cookie))
                .andExpect(status().isUnauthorized());

        doThrow(new ProfileRequestException(HttpStatus.SERVICE_UNAVAILABLE, "SESSION_UNAVAILABLE"))
                .when(sessionStatus).requireActive("Bearer " + ABSENT_PROFILE_TOKEN);
        mockMvc.perform(get("/api/patients/me").cookie(cookie))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void createsProfileAndOnePendingWelcomeAndReportsBothDuplicateConflicts() throws Exception {
        create(CREATION_TOKEN, PROFILE_REQUEST)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/patients/me"))
                .andExpect(jsonPath("$.fullName").value("María-José O'Neill"))
                .andExpect(jsonPath("$.welcomeStatus").value("PENDING"))
                .andExpect(jsonPath("$.identificationNumber").doesNotExist());

        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer " + CREATION_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mobileNumber").value("0900000000"))
                .andExpect(jsonPath("$.address").value("Quito"));

        create(CREATION_TOKEN, PROFILE_REQUEST)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROFILE_EXISTS"));
        create(OTHER_CREATION_TOKEN, PROFILE_REQUEST)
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
    void rejectsInvalidFieldsAndForbiddenSessions() throws Exception {
        create(OTHER_CREATION_TOKEN, PROFILE_REQUEST.replace("0900000000", "0800000000"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value("mobileNumber"));
        create(OTHER_CREATION_TOKEN, PROFILE_REQUEST.replace("1995-05-10", "1995-02-30"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("birthDate"));
        create(OTHER_CREATION_TOKEN, PROFILE_REQUEST.replace("0100000017", "0100000018"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("identificationNumber"));
        create(OTHER_CREATION_TOKEN, PROFILE_REQUEST.replace("\"0100000017\"", "100000017"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value("identificationNumber"));
        create(OTHER_CREATION_TOKEN, PROFILE_REQUEST.replace("  María-José O'Neill  ", " "))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REQUIRED"))
                .andExpect(jsonPath("$.field").value("fullName"));
        create(OTHER_CREATION_TOKEN, PROFILE_REQUEST.replace("\"contactEmail\":\"ana@gmail.com\",", ""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REQUIRED"))
                .andExpect(jsonPath("$.field").value("contactEmail"));
        create(OTHER_CREATION_TOKEN, PROFILE_REQUEST.replace("ana@gmail.com", "ana@example.com"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("contactEmail"));
        create(OTHER_CREATION_TOKEN, PROFILE_REQUEST.replace("\"address\"", "\"accountId\""))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        create(STAFF_TOKEN, PROFILE_REQUEST)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        create(EXPIRED_TOKEN, PROFILE_REQUEST)
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private ResultActions create(String token, String payload) throws Exception {
        return mockMvc.perform(post("/api/patients").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(payload));
    }

    @Test
    void editsOnlySubmittedContactFieldsAndKeepsTheFirstWelcomeSnapshot() throws Exception {
        create(EDIT_TOKEN, PROFILE_REQUEST.replace("0100000017", "0100000025"))
                .andExpect(status().isCreated());
        jdbc.update("UPDATE patient_profiles SET updated_at = created_at - INTERVAL '1 minute' WHERE auth_account_id = ?",
                EDIT_ACCOUNT_ID);

        edit(EDIT_TOKEN, """
                {"mobileNumber":"+593981234567","contactEmail":"new@gmail.com"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mobileNumber").value("0981234567"))
                .andExpect(jsonPath("$.contactEmail").value("new@gmail.com"))
                .andExpect(jsonPath("$.address").value("Quito"));
        edit(EDIT_TOKEN, """
                {"mobileNumber":"0981234567","contactEmail":" NEW@HOTMAIL.COM "}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contactEmail").value("new@hotmail.com"));
        edit(EDIT_TOKEN, """
                {"contactEmail":"new@example.com"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("contactEmail"));
        edit(EDIT_TOKEN, """
                {"contactEmail":null,"address":"  Cuenca  "}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mobileNumber").value("0981234567"))
                .andExpect(jsonPath("$.contactEmail").isEmpty())
                .andExpect(jsonPath("$.address").value("Cuenca"));
        edit(EDIT_TOKEN, """
                {"address":null}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.address").isEmpty());

        edit(EDIT_TOKEN, """
                {"mobileNumber":"0900000000","contactEmail":"invalid email"}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FIELD"))
                .andExpect(jsonPath("$.field").value("contactEmail"));

        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer " + EDIT_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("María-José O'Neill"))
                .andExpect(jsonPath("$.identificationNumber").value("0100000025"))
                .andExpect(jsonPath("$.birthDate").value("1995-05-10"))
                .andExpect(jsonPath("$.contactEmail").isEmpty())
                .andExpect(jsonPath("$.mobileNumber").value("0981234567"));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM outbox
                JOIN patient_profiles ON patient_profiles.id = outbox.patient_profile_id
                WHERE auth_account_id = ?
                  AND payload = jsonb_build_object('fullName', full_name, 'contactEmail', 'ana@gmail.com')
                  AND updated_at >= patient_profiles.created_at
                """, Integer.class, EDIT_ACCOUNT_ID));
    }

    @ParameterizedTest
    @ValueSource(strings = {"fullName", "birthDate", "identificationNumber", "accountId"})
    void rejectsReadOnlyProfileFields(String field) throws Exception {
        edit(EDIT_TOKEN, "{\"%s\":null}".formatted(field))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("READ_ONLY_FIELD"))
                .andExpect(jsonPath("$.field").value(field));
    }

    @Test
    void distinguishesMissingProfileAndRejectsInvalidPatches() throws Exception {
        String change = "{\"address\":\"Cuenca\"}";
        edit(ABSENT_PROFILE_TOKEN, change)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PROFILE_NOT_FOUND"));
        edit(EXPIRED_TOKEN, change)
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        edit(EDIT_TOKEN, "{}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EMPTY_PATCH"));
        edit(EDIT_TOKEN, "{\"unknownField\":true}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("unknownField"));
        edit(EDIT_TOKEN, "{\"mobileNumber\":null}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("mobileNumber"));
        mockMvc.perform(get("/api/patients/me").header("Authorization", "Bearer " + EDIT_TOKEN)
                        .param("accountId", OTHER_CREATION_ACCOUNT_ID.toString()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private ResultActions edit(String token, String payload) throws Exception {
        return mockMvc.perform(patch("/api/patients/me").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(payload));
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
