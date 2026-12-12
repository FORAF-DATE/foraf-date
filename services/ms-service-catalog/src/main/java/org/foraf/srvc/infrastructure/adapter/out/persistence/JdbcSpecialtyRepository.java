package org.foraf.srvc.infrastructure.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.srvc.domain.model.Specialty;
import org.foraf.srvc.domain.port.out.SpecialtyRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSpecialtyRepository implements SpecialtyRepository {

    private static final String COLUMNS = "id, code, name, description, active";

    private final JdbcClient jdbc;

    public JdbcSpecialtyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Specialty> findById(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM specialties WHERE id = :id")
                .param("id", id)
                .query(JdbcSpecialtyRepository::map)
                .optional();
    }

    @Override
    public List<Specialty> findAll(boolean includeInactive) {
        String filter = includeInactive ? "" : " WHERE active";
        return jdbc.sql("SELECT " + COLUMNS + " FROM specialties" + filter + " ORDER BY name")
                .query(JdbcSpecialtyRepository::map)
                .list();
    }

    private static Specialty map(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new Specialty(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("description"), rs.getBoolean("active"));
    }
}
