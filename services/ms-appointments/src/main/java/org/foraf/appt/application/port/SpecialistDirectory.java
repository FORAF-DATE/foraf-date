package org.foraf.appt.application.port;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface SpecialistDirectory {

    /** Names by id, including specialists who are no longer active. */
    Map<UUID, String> names(Set<UUID> specialistIds);
}
