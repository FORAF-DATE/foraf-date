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

    public PatientProfile insertWithWelcomeEvent(UUID accountId, PatientProfile profile) {
        return jdbc.sql("""
                WITH profile AS (
                    INSERT INTO patient_profiles (id, auth_account_id, full_name, identification_number,
                                                  birth_date, whatsapp_number, contact_email, address)
                    VALUES (:id, :accountId, :fullName, :identificationNumber,
                            :birthDate, :whatsappNumber, :contactEmail, :address)
                    RETURNING id, full_name, identification_number, birth_date, whatsapp_number, contact_email, address
                ), event AS (
                    INSERT INTO outbox (event_id, patient_profile_id, event_type, payload)
                    SELECT :eventId, id, 'PATIENT_PROFILE_COMPLETED',
                           jsonb_build_object('fullName', full_name, 'whatsappNumber', whatsapp_number)
                    FROM profile
                    RETURNING patient_profile_id
                )
                SELECT profile.* FROM profile JOIN event ON event.patient_profile_id = profile.id
                """)
                .param("accountId", accountId)
                .param("eventId", UUID.randomUUID())
                .param("id", profile.id())
                .param("fullName", profile.fullName())
                .param("identificationNumber", profile.identificationNumber())
                .param("birthDate", profile.birthDate())
                .param("whatsappNumber", profile.whatsappNumber())
                .param("contactEmail", profile.contactEmail())
                .param("address", profile.address())
                .query(PatientProfile.class)
                .single();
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
