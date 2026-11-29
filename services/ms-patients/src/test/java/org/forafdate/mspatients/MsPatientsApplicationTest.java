package org.forafdate.mspatients;

import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "server.port=0")
@AutoConfigureMockMvc
@Testcontainers
class MsPatientsApplicationTest {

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
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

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
