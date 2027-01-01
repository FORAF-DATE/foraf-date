package org.foraf.medp.infrastructure.persistence;

import java.time.LocalTime;
import org.foraf.medp.application.port.ClinicHoursRepository;
import org.foraf.medp.domain.ClinicHours;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcClinicHoursRepository implements ClinicHoursRepository {

    private final JdbcClient jdbc;

    public JdbcClinicHoursRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public ClinicHours current() {
        return jdbc.sql("SELECT opening, closing FROM clinic_hours WHERE id = 1")
                .query((rs, row) -> new ClinicHours(rs.getObject("opening", LocalTime.class),
                        rs.getObject("closing", LocalTime.class)))
                .single();
    }

    @Override
    public void save(ClinicHours hours) {
        jdbc.sql("UPDATE clinic_hours SET opening = :opening, closing = :closing WHERE id = 1")
                .param("opening", hours.opening())
                .param("closing", hours.closing())
                .update();
    }
}
