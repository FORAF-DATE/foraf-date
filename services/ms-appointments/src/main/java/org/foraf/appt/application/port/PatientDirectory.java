package org.foraf.appt.application.port;

import java.util.UUID;

public interface PatientDirectory {

    boolean hasProfile(UUID patientId);
}
