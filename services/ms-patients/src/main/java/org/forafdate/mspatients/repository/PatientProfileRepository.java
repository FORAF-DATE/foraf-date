package org.forafdate.mspatients.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.forafdate.mspatients.model.PatientIdentity;
import org.forafdate.mspatients.model.PatientProfile;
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
                           jsonb_build_object('fullName', full_name, 'contactEmail', contact_email)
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

    /** Matches the whole cédula or any part of the name, ignoring case and accents. */
    public List<PatientIdentity> search(String term, int limit) {
        return jdbc.sql("""
                SELECT auth_account_id AS patient_id, full_name, identification_number, birth_date
                FROM patient_profiles
                WHERE identification_number = :term
                   OR strpos(translate(lower(full_name), 'áéíóúü', 'aeiouu'),
                             translate(lower(:term), 'áéíóúü', 'aeiouu')) > 0
                ORDER BY full_name, identification_number
                LIMIT :limit
                """)
                .param("term", term)
                .param("limit", limit)
                .query(PatientIdentity.class)
                .list();
    }

    public List<PatientIdentity> findByAuthAccountIds(Collection<UUID> accountIds) {
        return jdbc.sql("""
                SELECT auth_account_id AS patient_id, full_name, identification_number, birth_date
                FROM patient_profiles
                WHERE auth_account_id IN (:accountIds)
                """)
                .param("accountIds", accountIds)
                .query(PatientIdentity.class)
                .list();
    }

    public Optional<PatientProfile> updateContactDetails(UUID accountId, String whatsappNumber,
            boolean changeEmail, String contactEmail, boolean changeAddress, String address) {
        return jdbc.sql("""
                UPDATE patient_profiles
                SET whatsapp_number = coalesce(:whatsappNumber, whatsapp_number),
                    contact_email = CASE WHEN :changeEmail THEN :contactEmail ELSE contact_email END,
                    address = CASE WHEN :changeAddress THEN :address ELSE address END,
                    updated_at = now()
                WHERE auth_account_id = :accountId
                RETURNING id, full_name, identification_number, birth_date, whatsapp_number, contact_email, address
                """)
                .param("accountId", accountId)
                .param("whatsappNumber", whatsappNumber)
                .param("changeEmail", changeEmail)
                .param("contactEmail", contactEmail)
                .param("changeAddress", changeAddress)
                .param("address", address)
                .query(PatientProfile.class)
                .optional();
    }
}
