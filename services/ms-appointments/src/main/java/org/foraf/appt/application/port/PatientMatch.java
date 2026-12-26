package org.foraf.appt.application.port;

import java.time.LocalDate;
import java.util.UUID;

/** What reception needs to tell patients apart. */
public record PatientMatch(UUID patientId, String fullName, String identificationNumber, LocalDate birthDate) {
}
