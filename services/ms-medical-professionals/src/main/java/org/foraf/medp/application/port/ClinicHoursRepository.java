package org.foraf.medp.application.port;

import org.foraf.medp.domain.ClinicHours;

public interface ClinicHoursRepository {

    ClinicHours current();

    void save(ClinicHours hours);
}
