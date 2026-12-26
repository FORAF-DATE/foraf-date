package org.foraf.appt.application.port;

import java.util.List;
import java.util.UUID;

public interface PatientDirectory {

    boolean hasProfile(UUID patientId);

    /** By whole cédula or part of the name. */
    List<PatientMatch> search(String term);
}
