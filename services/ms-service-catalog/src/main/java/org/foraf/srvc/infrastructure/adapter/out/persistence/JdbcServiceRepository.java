package org.foraf.srvc.infrastructure.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcServiceRepository implements ServiceRepository {

    private static final String COLUMNS = "s.id, s.specialty_id, s.code, s.name, s.description, s.duration_minutes, p.price, "
            + "s.requires_preparation, s.active, s.created_by, s.created_at, s.updated_at";
    /** Every service shows the single standard price, which is not stored per service. */
    private static final String FROM = " FROM ophthalmic_services s CROSS JOIN catalog_standard_price p";

    private final JdbcClient jdbc;

    public JdbcServiceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void updateStatus(UUID id, boolean active, Instant updatedAt) {
        jdbc.sql("UPDATE ophthalmic_services SET active = :active, updated_at = :updatedAt WHERE id = :id")
                .param("id", id)
                .param("active", active)
                .param("updatedAt", timestamp(updatedAt))
                .update();
    }

    @Override
    public Optional<OphthalmicService> findById(UUID id) {
        Map<UUID, Set<UUID>> compatible = loadCompatible("WHERE service_id = :id", id);
        return jdbc.sql("SELECT " + COLUMNS + FROM + " WHERE s.id = :id")
                .param("id", id)
                .query((rs, rowNum) -> map(rs, compatible))
                .optional();
    }

    @Override
    public List<OphthalmicService> findAll(boolean includeInactive) {
        String filter = includeInactive ? "" : " WHERE s.active";
        Map<UUID, Set<UUID>> compatible = loadCompatible("", null);
        return jdbc.sql("SELECT " + COLUMNS + FROM + filter + " ORDER BY s.name")
                .query((rs, rowNum) -> map(rs, compatible))
                .list();
    }

    /** Reads the compatible specialties grouped by service; {@code serviceId} is only bound when the filter uses it. */
    private Map<UUID, Set<UUID>> loadCompatible(String where, UUID serviceId) {
        JdbcClient.StatementSpec statement = jdbc.sql(
                "SELECT service_id, specialty_id FROM service_compatible_specialties " + where);
        if (serviceId != null) {
            statement = statement.param("id", serviceId);
        }
        Map<UUID, Set<UUID>> result = new HashMap<>();
        statement.query((rs, rowNum) -> {
            result.computeIfAbsent(rs.getObject("service_id", UUID.class), key -> new HashSet<>())
                    .add(rs.getObject("specialty_id", UUID.class));
            return null;
        }).list();
        return result;
    }

    private static java.sql.Timestamp timestamp(Instant instant) {
        return java.sql.Timestamp.from(instant);
    }

    private static OphthalmicService map(ResultSet rs, Map<UUID, Set<UUID>> compatible) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        return new OphthalmicService(
                id,
                rs.getObject("specialty_id", UUID.class),
                compatible.getOrDefault(id, Set.of()),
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
