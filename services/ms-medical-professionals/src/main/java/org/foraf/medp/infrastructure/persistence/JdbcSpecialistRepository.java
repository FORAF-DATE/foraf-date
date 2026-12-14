package org.foraf.medp.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.domain.DuplicateLicenseNumberException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistAlreadyRegisteredException;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.SpecialistStatus;
import org.foraf.medp.domain.Specialty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
public class JdbcSpecialistRepository implements SpecialistRepository {

    private static final String LICENSE_CONSTRAINT = "uq_specialists_license";
    private static final String AUTH_USER_CONSTRAINT = "uq_specialists_auth_user";

    private static final String SELECT_SPECIALISTS = """
            SELECT s.id, s.auth_user_id, s.full_name, s.professional_license_number, s.contact_email,
                   s.status, s.created_at, s.updated_at
            FROM specialists s
            """;

    private final JdbcClient jdbc;

    public JdbcSpecialistRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void create(Specialist specialist) {
        try {
            jdbc.sql("""
                            INSERT INTO specialists (id, auth_user_id, full_name, professional_license_number,
                                                     contact_email, status, created_at, updated_at)
                            VALUES (:id, :authUserId, :fullName, :license, :email, :status, :createdAt, :updatedAt)
                            """)
                    .param("id", specialist.id())
                    .param("authUserId", specialist.authUserId())
                    .param("fullName", specialist.fullName())
                    .param("license", specialist.professionalLicenseNumber())
                    .param("email", specialist.contactEmail())
                    .param("status", specialist.status().name())
                    .param("createdAt", timestamp(specialist.createdAt()))
                    .param("updatedAt", timestamp(specialist.updatedAt()))
                    .update();
            insertSpecialties(specialist);
            insertServices(specialist);
        } catch (DuplicateKeyException exception) {
            throw translate(exception, specialist);
        }
    }

    @Override
    public void update(Specialist specialist) {
        try {
            int updated = jdbc.sql("""
                            UPDATE specialists
                            SET full_name = :fullName, professional_license_number = :license,
                                contact_email = :email, status = :status, updated_at = :updatedAt
                            WHERE id = :id
                            """)
                    .param("id", specialist.id())
                    .param("fullName", specialist.fullName())
                    .param("license", specialist.professionalLicenseNumber())
                    .param("email", specialist.contactEmail())
                    .param("status", specialist.status().name())
                    .param("updatedAt", timestamp(specialist.updatedAt()))
                    .update();
            if (updated == 0) {
                throw new SpecialistNotFoundException(specialist.id());
            }
            jdbc.sql("DELETE FROM specialist_specialties WHERE specialist_id = :id")
                    .param("id", specialist.id())
                    .update();
            insertSpecialties(specialist);
            jdbc.sql("DELETE FROM specialist_services WHERE specialist_id = :id")
                    .param("id", specialist.id())
                    .update();
            insertServices(specialist);
        } catch (DuplicateKeyException exception) {
            throw translate(exception, specialist);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Specialist> findById(UUID id) {
        List<SpecialistRow> rows = jdbc.sql(SELECT_SPECIALISTS + " WHERE s.id = :id")
                .param("id", id)
                .query(JdbcSpecialistRepository::mapRow)
                .list();
        return assemble(rows).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Specialist> findByAuthUserId(UUID authUserId) {
        List<SpecialistRow> rows = jdbc.sql(SELECT_SPECIALISTS + " WHERE s.auth_user_id = :authUserId")
                .param("authUserId", authUserId)
                .query(JdbcSpecialistRepository::mapRow)
                .list();
        return assemble(rows).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Specialist> search(UUID specialtyId, SpecialistStatus status) {
        StringBuilder sql = new StringBuilder(SELECT_SPECIALISTS).append(" WHERE 1 = 1");
        Map<String, Object> params = new HashMap<>();
        if (status != null) {
            sql.append(" AND s.status = :status");
            params.put("status", status.name());
        }
        if (specialtyId != null) {
            sql.append("""
                     AND EXISTS (SELECT 1 FROM specialist_specialties ss
                                 WHERE ss.specialist_id = s.id AND ss.specialty_id = :specialtyId)
                    """);
            params.put("specialtyId", specialtyId);
        }
        sql.append(" ORDER BY s.full_name, s.id");
        return assemble(jdbc.sql(sql.toString()).params(params).query(JdbcSpecialistRepository::mapRow).list());
    }

    private void insertSpecialties(Specialist specialist) {
        for (Specialty specialty : specialist.specialties()) {
            jdbc.sql("INSERT INTO specialist_specialties (specialist_id, specialty_id) VALUES (:specialistId, :specialtyId)")
                    .param("specialistId", specialist.id())
                    .param("specialtyId", specialty.id())
                    .update();
        }
    }

    private void insertServices(Specialist specialist) {
        for (UUID serviceId : specialist.serviceIds()) {
            jdbc.sql("INSERT INTO specialist_services (specialist_id, service_id) VALUES (:specialistId, :serviceId)")
                    .param("specialistId", specialist.id())
                    .param("serviceId", serviceId)
                    .update();
        }
    }

    private Map<UUID, Set<UUID>> loadServices(Collection<UUID> specialistIds) {
        Map<UUID, Set<UUID>> result = new HashMap<>();
        jdbc.sql("SELECT specialist_id, service_id FROM specialist_services WHERE specialist_id IN (:ids)")
                .param("ids", specialistIds)
                .query((rs, rowNum) -> {
                    result.computeIfAbsent(rs.getObject("specialist_id", UUID.class), key -> new HashSet<>())
                            .add(rs.getObject("service_id", UUID.class));
                    return null;
                })
                .list();
        return result;
    }

    private List<Specialist> assemble(List<SpecialistRow> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = rows.stream().map(SpecialistRow::id).toList();
        Map<UUID, List<Specialty>> specialtiesBySpecialist = loadSpecialties(ids);
        Map<UUID, Set<UUID>> servicesBySpecialist = loadServices(ids);
        return rows.stream()
                .map(row -> new Specialist(row.id(), row.authUserId(), row.fullName(), row.licenseNumber(),
                        row.contactEmail(), row.status(), specialtiesBySpecialist.get(row.id()),
                        servicesBySpecialist.get(row.id()), row.createdAt(), row.updatedAt()))
                .toList();
    }

    private Map<UUID, List<Specialty>> loadSpecialties(Collection<UUID> specialistIds) {
        Map<UUID, List<Specialty>> result = new HashMap<>();
        jdbc.sql("""
                        SELECT ss.specialist_id, sp.id, sp.name, sp.active
                        FROM specialist_specialties ss
                        JOIN specialties sp ON sp.id = ss.specialty_id
                        WHERE ss.specialist_id IN (:ids)
                        ORDER BY sp.name
                        """)
                .param("ids", specialistIds)
                .query((rs, rowNum) -> {
                    result.computeIfAbsent(rs.getObject("specialist_id", UUID.class), key -> new ArrayList<>())
                            .add(new Specialty(rs.getObject("id", UUID.class), rs.getString("name"),
                                    rs.getBoolean("active")));
                    return null;
                })
                .list();
        return result;
    }

    private static SpecialistRow mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new SpecialistRow(
                rs.getObject("id", UUID.class),
                rs.getObject("auth_user_id", UUID.class),
                rs.getString("full_name"),
                rs.getString("professional_license_number"),
                rs.getString("contact_email"),
                SpecialistStatus.valueOf(rs.getString("status")),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant());
    }

    private static RuntimeException translate(DuplicateKeyException exception, Specialist specialist) {
        String detail = String.valueOf(exception.getMostSpecificCause().getMessage());
        if (detail.contains(LICENSE_CONSTRAINT)) {
            return new DuplicateLicenseNumberException(specialist.professionalLicenseNumber());
        }
        if (detail.contains(AUTH_USER_CONSTRAINT)) {
            return new SpecialistAlreadyRegisteredException(specialist.authUserId());
        }
        return exception;
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private record SpecialistRow(UUID id, UUID authUserId, String fullName, String licenseNumber,
                                 String contactEmail, SpecialistStatus status, Instant createdAt,
                                 Instant updatedAt) {
    }
}
