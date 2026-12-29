package org.foraf.pay.application.port;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** What MS-Payments asks MS-Patients to find people at the desk. Nothing of it is stored. */
public interface Patients {

    record Patient(UUID patientId, String fullName) {
    }

    Optional<Patient> byIdentification(String identificationNumber);

    /** Names by patient; one without a profile is left out. */
    Map<UUID, String> names(Set<UUID> patientIds);
}
