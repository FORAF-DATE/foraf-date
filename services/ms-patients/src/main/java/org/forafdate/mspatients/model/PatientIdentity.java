package org.forafdate.mspatients.model;

import java.time.LocalDate;
import java.util.UUID;

/** What staff need to tell patients apart; {@code patientId} is the patient's account id. */
public record PatientIdentity(UUID patientId, String fullName, String identificationNumber, LocalDate birthDate) {
}
