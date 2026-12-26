package org.foraf.appt.application.port;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface PatientDirectory {

    boolean hasProfile(UUID patientId);

    /** Names by id. */
    Map<UUID, String> names(Set<UUID> patientIds);

    /** By whole cédula or part of the name. */
    List<PatientMatch> search(String term);
}
