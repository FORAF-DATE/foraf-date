package org.foraf.srvc.infrastructure.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.srvc.domain.exception.DuplicateServiceException;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcServiceRepository implements ServiceRepository {

    private static final String COLUMNS = "id, specialty_id, code, name, description, duration_minutes, price, "
            + "requires_preparation, active, created_by, created_at, updated_at";

    private final JdbcClient jdbc;

    public JdbcServiceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void create(OphthalmicService service) {
        try {
            jdbc.sql("""
                    INSERT INTO ophthalmic_services (id, specialty_id, code, name, description, duration_minutes,
                        price, requires_preparation, active, created_by, created_at, updated_at)
                    VALUES (:id, :specialtyId, :code, :name, :description, :durationMinutes, :price,
                        :requiresPreparation, :active, :createdBy, :createdAt, :updatedAt)
                    """)
                    .param("id", service.id())
                    .param("specialtyId", service.specialtyId())
                    .param("code", service.code())
                    .param("name", service.name())
                    .param("description", service.description())
                    .param("durationMinutes", service.durationMinutes())
                    .param("price", service.price())
                    .param("requiresPreparation", service.requiresPreparation())
                    .param("active", service.active())
                    .param("createdBy", service.createdBy())
                    .param("createdAt", timestamp(service.createdAt()))
                    .param("updatedAt", timestamp(service.updatedAt()))
                    .update();
        } catch (DuplicateKeyException exception) {
            throw duplicate(service, exception);
        }
    }

    @Override
    public void update(OphthalmicService service) {
        try {
            jdbc.sql("""
                    UPDATE ophthalmic_services
                    SET specialty_id = :specialtyId, code = :code, name = :name, description = :description,
                        duration_minutes = :durationMinutes, price = :price,
                        requires_preparation = :requiresPreparation, active = :active, updated_at = :updatedAt
                    WHERE id = :id
                    """)
                    .param("id", service.id())
                    .param("specialtyId", service.specialtyId())
                    .param("code", service.code())
                    .param("name", service.name())
                    .param("description", service.description())
                    .param("durationMinutes", service.durationMinutes())
                    .param("price", service.price())
                    .param("requiresPreparation", service.requiresPreparation())
                    .param("active", service.active())
                    .param("updatedAt", timestamp(service.updatedAt()))
                    .update();
        } catch (DuplicateKeyException exception) {
            throw duplicate(service, exception);
        }
    }

    @Override
    public Optional<OphthalmicService> findById(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM ophthalmic_services WHERE id = :id")
                .param("id", id)
                .query(JdbcServiceRepository::map)
                .optional();
    }

    @Override
    public List<OphthalmicService> findAll(boolean includeInactive) {
        String filter = includeInactive ? "" : " WHERE active";
        return jdbc.sql("SELECT " + COLUMNS + " FROM ophthalmic_services" + filter + " ORDER BY name")
                .query(JdbcServiceRepository::map)
                .list();
    }

    @Override
    public boolean existsByCode(String code, UUID excludedId) {
        return exists("code", code, excludedId);
    }

    @Override
    public boolean existsByName(String name, UUID excludedId) {
        return exists("name", name, excludedId);
    }

    private boolean exists(String column, String value, UUID excludedId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM ophthalmic_services WHERE " + column
                        + " = :value AND (CAST(:excludedId AS uuid) IS NULL OR id <> :excludedId))")
                .param("value", value)
                .param("excludedId", excludedId, java.sql.Types.OTHER)
                .query(Boolean.class)
                .single();
    }

    /** The unique constraints are the last line of defense against concurrent duplicate writes. */
    private static DuplicateServiceException duplicate(OphthalmicService service, DuplicateKeyException exception) {
        String message = String.valueOf(exception.getMessage());
        return message.contains("uq_ophthalmic_services_code")
                ? new DuplicateServiceException("code", service.code())
                : new DuplicateServiceException("name", service.name());
    }

    private static java.sql.Timestamp timestamp(Instant instant) {
        return java.sql.Timestamp.from(instant);
    }

    private static OphthalmicService map(ResultSet rs, int rowNum) throws SQLException {
        return new OphthalmicService(
                rs.getObject("id", UUID.class),
                rs.getObject("specialty_id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getInt("duration_minutes"),
                rs.getBigDecimal("price"),
                rs.getBoolean("requires_preparation"),
                rs.getBoolean("active"),
                rs.getString("created_by"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }
}
