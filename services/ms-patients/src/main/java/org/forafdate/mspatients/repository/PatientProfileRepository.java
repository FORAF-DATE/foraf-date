package org.forafdate.mspatients.repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PatientProfileRepository {

    private final JdbcClient jdbc;

    public PatientProfileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<PatientProfile> findByAuthAccountId(UUID accountId) {
        return jdbc.sql("""
                SELECT id, full_name, identification_number, birth_date,
                       whatsapp_number, contact_email, address
                FROM patient_profiles
                WHERE auth_account_id = :accountId
                """)
                .param("accountId", accountId)
                .query(PatientProfile.class)
                .optional();
    }

    public record PatientProfile(UUID id, String fullName, String identificationNumber,
            LocalDate birthDate, String whatsappNumber, String contactEmail, String address) {
    }
}
