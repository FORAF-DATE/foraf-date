package org.foraf.medp.infrastructure.persistence;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.application.port.SpecialtyRepository;
import org.foraf.medp.domain.Specialty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSpecialtyRepository implements SpecialtyRepository {

    private final JdbcClient jdbc;

    public JdbcSpecialtyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Specialty> findByIds(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT id, name, active FROM specialties WHERE id IN (:ids) ORDER BY name")
                .param("ids", ids)
                .query((rs, rowNum) -> new Specialty(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getBoolean("active")))
                .list();
    }
}
